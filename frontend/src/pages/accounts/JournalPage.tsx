import { useState } from 'react';
import { Alert, App, Button, DatePicker, Descriptions, Drawer, Flex, Input, Modal, Select, Table, Tag, Typography } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate } from '@tanstack/react-router';
import dayjs, { type Dayjs } from 'dayjs';
import { Plus, Search, Undo2 } from 'lucide-react';
import { http } from '@/lib/http';
import { errorMessage } from '@/lib/api-error';
import { amount, dateOnly, dateTime } from '@/lib/format';
import { useDebounced } from '@/lib/use-debounced';
import { useCan } from '@/auth/ability';
import { PageHeader } from '@/components/PageHeader';
import type { Page } from '../admin/api';
import { SOURCE_LABEL, type JournalEntry } from './api';

export function JournalPage() {
  const navigate = useNavigate();
  const canWrite = useCan('accounting.journals.write');
  const [range, setRange] = useState<[Dayjs, Dayjs]>([dayjs().startOf('month'), dayjs()]);
  const [sourceType, setSourceType] = useState('');
  const [q, setQ] = useState('');
  const [page, setPage] = useState(0);
  const [openId, setOpenId] = useState<number | null>(null);
  const term = useDebounced(q);

  const params = new URLSearchParams({
    from: range[0].format('YYYY-MM-DD'), to: range[1].format('YYYY-MM-DD'), sourceType, q: term,
    page: String(page), size: '50',
  });
  const list = useQuery({
    queryKey: ['journal', params.toString()],
    queryFn: () => http.get<Page<JournalEntry>>(`/accounting/journal?${params}`),
  });

  return (
    <>
      <PageHeader title="Journal" description="Every posting, newest first. Entries are never edited: a mistake is fixed with a reversal."
        actions={canWrite && <Button type="primary" icon={<Plus size={16} />} onClick={() => void navigate({ to: '/accounts/voucher' })}>New voucher</Button>} />
      <Flex gap={8} wrap style={{ marginBottom: 16 }}>
        <DatePicker.RangePicker value={range} allowClear={false}
          onChange={(v) => { if (v?.[0] && v[1]) { setRange([v[0], v[1]]); setPage(0); } }} />
        <Select value={sourceType} style={{ width: 180 }} onChange={(v) => { setSourceType(v); setPage(0); }}
          options={[{ value: '', label: 'All kinds' }, ...Object.entries(SOURCE_LABEL).map(([value, label]) => ({ value, label }))]} />
        <Input allowClear prefix={<Search size={16} />} placeholder="Number, text or reference" style={{ width: 260 }}
          onChange={(e) => { setQ(e.target.value); setPage(0); }} />
      </Flex>
      <Table<JournalEntry>
        rowKey="id" loading={list.isLoading} dataSource={list.data?.items ?? []} scroll={{ x: 760 }}
        onRow={(e) => ({ onClick: () => setOpenId(e.id), style: { cursor: 'pointer' } })}
        pagination={{ current: page + 1, pageSize: 50, total: list.data?.total ?? 0, showSizeChanger: false,
          onChange: (p) => setPage(p - 1), hideOnSinglePage: true }}
        columns={[
          { title: 'Date', dataIndex: 'entryDate', width: 130, render: (d: string) => dateOnly(d) },
          { title: 'No.', dataIndex: 'entryNo', width: 120 },
          { title: 'Kind', dataIndex: 'sourceType', width: 140, render: (s: string) => SOURCE_LABEL[s] ?? s },
          { title: 'Narration', dataIndex: 'narration', ellipsis: true },
          { title: 'Amount (Rs)', dataIndex: 'total', align: 'right', width: 150, render: (v: number) => <span className="money">{amount(v, false)}</span> },
          {
            title: 'Status', key: 's', width: 120, render: (_, e) => e.status === 'REVERSED' ? <Tag>Reversed</Tag>
              : e.reversalOfId ? <Tag color="orange">Reversal</Tag> : <Tag color="green">Posted</Tag>,
          },
        ]}
      />
      {openId != null && <EntryDrawer id={openId} onClose={() => setOpenId(null)} onOpen={setOpenId} />}
    </>
  );
}

function EntryDrawer({ id, onClose, onOpen }: { id: number; onClose: () => void; onOpen: (id: number) => void }) {
  const { message } = App.useApp();
  const qc = useQueryClient();
  const canWrite = useCan('accounting.journals.write');
  const [reversing, setReversing] = useState(false);
  const [reason, setReason] = useState('');
  const [error, setError] = useState<string | null>(null);
  const entry = useQuery({ queryKey: ['journal-entry', id], queryFn: () => http.get<JournalEntry>(`/accounting/journal/${id}`) });

  const reverse = useMutation({
    mutationFn: () => http.post<JournalEntry>(`/accounting/journal/${id}/reverse`, { reason }),
    onSuccess: (r) => {
      message.success(`Reversed with ${r.entryNo}`);
      setReversing(false);
      void qc.invalidateQueries({ queryKey: ['journal'] });
      void qc.invalidateQueries({ queryKey: ['journal-entry'] });
      void qc.invalidateQueries({ queryKey: ['accounts'] });
    },
    onError: (e) => setError(errorMessage(e)),
  });

  const e = entry.data;
  const canReverse = canWrite && e?.status === 'POSTED' && !e.reversalOfId;
  return (
    <Drawer open width={720} onClose={onClose} loading={entry.isLoading} destroyOnHidden
      title={e ? `${e.entryNo} · ${dateOnly(e.entryDate)}` : 'Entry'}
      footer={canReverse && <Flex justify="end"><Button danger icon={<Undo2 size={16} />} onClick={() => setReversing(true)}>Reverse</Button></Flex>}>
      {e && (
        <>
          {e.status === 'REVERSED' && e.reversedById && (
            <Alert type="warning" showIcon style={{ marginBottom: 16 }} title="This entry was reversed"
              action={<Button size="small" onClick={() => onOpen(e.reversedById!)}>Open reversal</Button>} />
          )}
          {e.reversalOfId && (
            <Alert type="info" showIcon style={{ marginBottom: 16 }} title="This entry reverses another"
              action={<Button size="small" onClick={() => onOpen(e.reversalOfId!)}>Open original</Button>} />
          )}
          <Descriptions size="small" column={2} items={[
            { key: 'n', label: 'Narration', children: e.narration, span: 2 },
            { key: 'k', label: 'Kind', children: SOURCE_LABEL[e.sourceType] ?? e.sourceType },
            { key: 'r', label: 'Reference', children: e.reference ?? '—' },
            { key: 'b', label: 'Posted by', children: `${e.postedBy}, ${dateTime(e.postedAt)}` },
          ]} />
          <Table size="small" rowKey="lineNo" pagination={false} dataSource={e.lines} style={{ marginTop: 16 }}
            columns={[
              { title: 'Account', key: 'a', render: (_, l) => `${l.accountCode} · ${l.accountName}` },
              { title: 'Note', dataIndex: 'memo', render: (m: string | null) => m ?? '' },
              { title: 'Debit', dataIndex: 'debit', align: 'right', render: (v: number) => <span className="money">{amount(v)}</span> },
              { title: 'Credit', dataIndex: 'credit', align: 'right', render: (v: number) => <span className="money">{amount(v)}</span> },
            ]}
            summary={() => (
              <Table.Summary.Row>
                <Table.Summary.Cell index={0} colSpan={2}><Typography.Text strong>Total</Typography.Text></Table.Summary.Cell>
                <Table.Summary.Cell index={2} align="right"><strong className="money">{amount(e.total, false)}</strong></Table.Summary.Cell>
                <Table.Summary.Cell index={3} align="right"><strong className="money">{amount(e.total, false)}</strong></Table.Summary.Cell>
              </Table.Summary.Row>
            )} />
        </>
      )}
      <Modal open={reversing} title="Reverse this entry?" okText="Reverse" okButtonProps={{ danger: true, disabled: !reason.trim() }}
        confirmLoading={reverse.isPending} onOk={() => { setError(null); reverse.mutate(); }} onCancel={() => setReversing(false)}>
        <Typography.Paragraph type="secondary">
          A new entry with debits and credits swapped is posted today. The original stays in the books, marked reversed.
        </Typography.Paragraph>
        {error && <Alert type="error" showIcon title={error} style={{ marginBottom: 12 }} />}
        <Input.TextArea rows={2} maxLength={300} placeholder="Why? (required)" value={reason} onChange={(ev) => setReason(ev.target.value)} />
      </Modal>
    </Drawer>
  );
}
