import { useState } from 'react';
import { Alert, App, Button, Card, Flex, Input, Modal, Table, Typography } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from '@tanstack/react-router';
import { Lock, Undo2 } from 'lucide-react';
import { errorMessage } from '@/lib/api-error';
import { dateOnly, dateTime, rupees } from '@/lib/format';
import { PageHeader } from '@/components/PageHeader';
import { StatusPill } from '@/components/StatusPill';
import { useCan } from '@/auth';
import { setupApi, type Year } from './api';

const money = (v: number) => <span className="money" style={{ color: Number(v) < 0 ? 'var(--ant-color-error)' : undefined }}>{rupees(v)}</span>;

/** Close a financial year: its profit moves to Retained earnings and its months are locked. */
export function YearEndPage() {
  const { message, modal } = App.useApp();
  const qc = useQueryClient();
  const canClose = useCan('accounting.year-end.close');
  const years = useQuery({ queryKey: ['years'], queryFn: setupApi.years });
  const [undoing, setUndoing] = useState<Year | null>(null);
  const [reason, setReason] = useState('');

  const close = useMutation({
    mutationFn: (y: Year) => setupApi.closeYear(y.startDate),
    onSuccess: (y) => { message.success(`${y.label} closed. Profit ${rupees(y.profit)} moved to retained earnings.`); void qc.invalidateQueries(); },
    onError: (e) => message.error(errorMessage(e)),
  });
  const undo = useMutation({
    mutationFn: () => setupApi.undoYear(undoing!.startDate, reason),
    onSuccess: (y) => { message.success(`${y.label} is open again.`); setUndoing(null); setReason(''); void qc.invalidateQueries(); },
    onError: (e) => message.error(errorMessage(e)),
  });

  return (
    <>
      <PageHeader title="Year-end close"
        description="After a financial year ends and its figures are final, close it. Its profit moves into Retained earnings and every month of the year is locked." />
      <Alert type="info" showIcon style={{ marginBottom: 16 }}
        title={<>The financial year starts in the month set in <Link to="/admin/settings">Shop settings</Link>. Profit &amp; loss for a closed
          year still shows its figures; the balance sheet shows the profit under Retained earnings.</>} />
      <Card size="small">
        <Table<Year> rowKey="startDate" loading={years.isLoading} dataSource={years.data ?? []} pagination={false}
          columns={[
            { title: 'Year', key: 'y', render: (_, y) => <><strong>{y.label}</strong><br />
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>{dateOnly(y.startDate)} – {dateOnly(y.endDate)}</Typography.Text></> },
            { title: 'Income', dataIndex: 'income', align: 'right', render: money },
            { title: 'Expenses', dataIndex: 'expenses', align: 'right', render: money },
            { title: 'Profit', dataIndex: 'profit', align: 'right', render: (v: number) => <strong>{money(v)}</strong> },
            { title: 'Status', key: 's', render: (_, y) => (y.status === 'CLOSED'
              ? <><StatusPill tone="success">Closed</StatusPill><br />
                  <Typography.Text type="secondary" style={{ fontSize: 12 }}>{y.journalEntryNo ?? ''} · {y.closedBy} · {dateTime(y.closedAt)}</Typography.Text></>
              : y.status === 'READY' ? <StatusPill tone="warning">Ended, not closed</StatusPill>
                : <StatusPill tone="info">Current year</StatusPill>) },
            { key: 'a', align: 'right', render: (_, y) => canClose && (
              y.status === 'READY'
                ? <Button type="primary" icon={<Lock size={16} />} loading={close.isPending && close.variables?.startDate === y.startDate}
                    disabled={!y.lastMonthOpen}
                    title={y.lastMonthOpen ? undefined : 'Reopen the last month of this year first'}
                    onClick={() => modal.confirm({
                      title: `Close ${y.label}?`,
                      content: <>Profit of {rupees(y.profit)} moves to Retained earnings
                        {Number(y.drawings) !== 0 && <> and owner's drawings of {rupees(y.drawings)} come off Owner's capital</>}.
                        Every month from {dateOnly(y.startDate)} to {dateOnly(y.endDate)} will be locked.</>,
                      okText: 'Close the year', onOk: () => close.mutateAsync(y),
                    })}>Close year</Button>
                : y.status === 'CLOSED'
                  ? <Button icon={<Undo2 size={16} />} onClick={() => setUndoing(y)}>Undo</Button>
                  : null) },
          ]} />
      </Card>
      <Modal open={!!undoing} title={`Undo the ${undoing?.label} close?`} okText="Undo close" okButtonProps={{ danger: true, disabled: !reason.trim() }}
        confirmLoading={undo.isPending} onOk={() => undo.mutate()} onCancel={() => { setUndoing(null); setReason(''); }}>
        <Flex vertical gap={12}>
          <Typography.Text>The closing entry is reversed. First reopen the year's last month under{' '}
            <Link to="/accounts/periods">Accounts → Months</Link>; after fixing, close the year again.</Typography.Text>
          <Input.TextArea rows={2} maxLength={300} value={reason} placeholder="Why? e.g. A supplier bill was missed"
            onChange={(e) => setReason(e.target.value)} />
        </Flex>
      </Modal>
    </>
  );
}
