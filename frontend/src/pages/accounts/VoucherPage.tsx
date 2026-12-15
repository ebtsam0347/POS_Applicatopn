import { useState } from 'react';
import { Alert, App, Button, Card, DatePicker, Flex, Form, Input, InputNumber, Table, Tag, Typography } from 'antd';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useNavigate } from '@tanstack/react-router';
import dayjs, { type Dayjs } from 'dayjs';
import { Plus, Trash2 } from 'lucide-react';
import { http } from '@/lib/http';
import { errorMessage } from '@/lib/api-error';
import { amount } from '@/lib/format';
import { PageHeader } from '@/components/PageHeader';
import { AccountSelect } from './AccountSelect';
import type { JournalEntry } from './api';

type Line = { key: number; accountId?: number; debit?: number | null; credit?: number | null; memo?: string };

let nextKey = 3;

/** Manual journal voucher: rent, salaries, owner's drawings, corrections. */
export function VoucherPage() {
  const { message } = App.useApp();
  const qc = useQueryClient();
  const navigate = useNavigate();
  const [date, setDate] = useState<Dayjs>(dayjs());
  const [narration, setNarration] = useState('');
  const [reference, setReference] = useState('');
  const [lines, setLines] = useState<Line[]>([{ key: 1 }, { key: 2 }]);
  const [error, setError] = useState<string | null>(null);

  const set = (key: number, patch: Partial<Line>) => setLines((ls) => ls.map((l) => (l.key === key ? { ...l, ...patch } : l)));
  const debit = lines.reduce((s, l) => s + (Number(l.debit) || 0), 0);
  const credit = lines.reduce((s, l) => s + (Number(l.credit) || 0), 0);
  const diff = Math.round((debit - credit) * 100) / 100;
  const filled = lines.filter((l) => l.accountId && ((l.debit ?? 0) > 0 || (l.credit ?? 0) > 0));
  const ready = narration.trim() && filled.length >= 2 && diff === 0 && debit > 0;

  const post = useMutation({
    mutationFn: () => http.post<JournalEntry>('/accounting/journal', {
      date: date.format('YYYY-MM-DD'), narration, reference: reference || undefined,
      lines: filled.map((l) => ({ accountId: l.accountId, debit: l.debit || 0, credit: l.credit || 0, memo: l.memo })),
    }),
    onSuccess: (e) => {
      message.success(`Posted ${e.entryNo}`);
      void qc.invalidateQueries({ queryKey: ['journal'] });
      void qc.invalidateQueries({ queryKey: ['accounts'] });
      void navigate({ to: '/accounts/journal' });
    },
    onError: (e) => setError(errorMessage(e)),
  });

  return (
    <>
      <PageHeader title="New journal voucher" description="Each line is a debit or a credit. The two totals must be equal." />
      <Card>
        {error && <Alert type="error" showIcon title={error} style={{ marginBottom: 16 }} />}
        <Form layout="vertical" requiredMark={false}>
          <Flex gap={12} wrap>
            <Form.Item label="Date" style={{ width: 180 }}>
              <DatePicker value={date} allowClear={false} onChange={(d) => d && setDate(d)} style={{ width: '100%' }} />
            </Form.Item>
            <Form.Item label="What is it for?" style={{ flex: 1, minWidth: 260 }}>
              <Input value={narration} maxLength={500} placeholder="e.g. Shop rent for December"
                onChange={(e) => setNarration(e.target.value)} />
            </Form.Item>
            <Form.Item label="Reference" style={{ width: 200 }}>
              <Input value={reference} maxLength={80} placeholder="Receipt / cheque no." onChange={(e) => setReference(e.target.value)} />
            </Form.Item>
          </Flex>
        </Form>
        <Table<Line> rowKey="key" size="small" pagination={false} dataSource={lines} scroll={{ x: 760 }}
          columns={[
            { title: 'Account', key: 'a', render: (_, l) => <AccountSelect value={l.accountId} onChange={(v) => set(l.key, { accountId: v })} /> },
            {
              title: 'Debit', key: 'd', width: 150, render: (_, l) => (
                <InputNumber min={0} precision={2} value={l.debit ?? undefined} style={{ width: '100%' }}
                  onChange={(v) => set(l.key, { debit: v, credit: v ? null : l.credit })} />
              ),
            },
            {
              title: 'Credit', key: 'c', width: 150, render: (_, l) => (
                <InputNumber min={0} precision={2} value={l.credit ?? undefined} style={{ width: '100%' }}
                  onChange={(v) => set(l.key, { credit: v, debit: v ? null : l.debit })} />
              ),
            },
            { title: 'Note', key: 'm', width: 200, render: (_, l) => <Input value={l.memo} maxLength={200} onChange={(e) => set(l.key, { memo: e.target.value })} /> },
            {
              key: 'x', width: 48, render: (_, l) => (
                <Button type="text" aria-label="Remove line" icon={<Trash2 size={16} />} disabled={lines.length <= 2}
                  onClick={() => setLines((ls) => ls.filter((x) => x.key !== l.key))} />
              ),
            },
          ]}
          summary={() => (
            <Table.Summary.Row>
              <Table.Summary.Cell index={0}>
                <Button size="small" icon={<Plus size={14} />} onClick={() => setLines((ls) => [...ls, { key: nextKey++ }])}>Add line</Button>
              </Table.Summary.Cell>
              <Table.Summary.Cell index={1}><Typography.Text strong className="money">{amount(debit, false)}</Typography.Text></Table.Summary.Cell>
              <Table.Summary.Cell index={2}><Typography.Text strong className="money">{amount(credit, false)}</Typography.Text></Table.Summary.Cell>
              <Table.Summary.Cell index={3} colSpan={2}>
                {diff === 0 ? <Tag color="green">Balanced</Tag> : <Tag color="red">Difference {amount(Math.abs(diff), false)}</Tag>}
              </Table.Summary.Cell>
            </Table.Summary.Row>
          )}
        />
        <Flex justify="end" gap={8} style={{ marginTop: 16 }}>
          <Button onClick={() => void navigate({ to: '/accounts/journal' })}>Cancel</Button>
          <Button type="primary" disabled={!ready} loading={post.isPending} onClick={() => { setError(null); post.mutate(); }}>Post voucher</Button>
        </Flex>
      </Card>
    </>
  );
}
