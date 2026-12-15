import { App, Button, Popconfirm, Table, Tag } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import dayjs from 'dayjs';
import { http } from '@/lib/http';
import { errorMessage } from '@/lib/api-error';
import { dateTime } from '@/lib/format';
import { useCan } from '@/auth/ability';
import { PageHeader } from '@/components/PageHeader';
import type { Period } from './api';

type Row = { key: string; year: number; month: number; status: 'OPEN' | 'CLOSED'; closedAt: string | null; closedBy: string | null; ended: boolean };

/** The last 12 months, whether or not anything was posted yet. */
export function PeriodsPage() {
  const { message } = App.useApp();
  const qc = useQueryClient();
  const canClose = useCan('accounting.periods.close');
  const canReopen = useCan('accounting.periods.reopen');
  const periods = useQuery({ queryKey: ['periods'], queryFn: () => http.get<Period[]>('/accounting/periods') });

  const rows: Row[] = Array.from({ length: 12 }, (_, i) => {
    const m = dayjs().startOf('month').subtract(i, 'month');
    const p = periods.data?.find((x) => x.year === m.year() && x.month === m.month() + 1);
    return { key: m.format('YYYY-MM'), year: m.year(), month: m.month() + 1, status: p?.status ?? 'OPEN',
      closedAt: p?.closedAt ?? null, closedBy: p?.closedBy ?? null, ended: m.endOf('month').isBefore(dayjs(), 'day') };
  });

  const act = useMutation({
    mutationFn: ({ r, op }: { r: Row; op: 'close' | 'reopen' }) =>
      http.post(`/accounting/periods/${r.year}/${r.month}/${op}${op === 'reopen' ? '?reason=Reopened%20from%20Periods%20screen' : ''}`),
    onSuccess: () => { message.success('Done'); void qc.invalidateQueries({ queryKey: ['periods'] }); },
    onError: (e) => message.error(errorMessage(e)),
  });

  return (
    <>
      <PageHeader title="Months" description="Close a month once its accounts are checked. Nothing can be posted into a closed month." />
      <Table<Row> rowKey="key" loading={periods.isLoading} dataSource={rows} pagination={false}
        columns={[
          { title: 'Month', key: 'm', render: (_, r) => dayjs(`${r.key}-01`).format('MMMM YYYY') },
          { title: 'Status', dataIndex: 'status', render: (s: string) => (s === 'OPEN' ? <Tag color="green">Open</Tag> : <Tag>Closed</Tag>) },
          { title: 'Closed', key: 'c', render: (_, r) => (r.closedAt ? `${dateTime(r.closedAt)} by ${r.closedBy}` : '—') },
          {
            key: 'a', align: 'right', render: (_, r) => r.status === 'OPEN'
              ? canClose && r.ended && (
                <Popconfirm title={`Close ${dayjs(`${r.key}-01`).format('MMMM')}?`} description="Nothing more can be posted into it."
                  onConfirm={() => act.mutate({ r, op: 'close' })}><Button size="small">Close month</Button></Popconfirm>)
              : canReopen && (
                <Popconfirm title="Reopen this month?" onConfirm={() => act.mutate({ r, op: 'reopen' })}>
                  <Button size="small">Reopen</Button></Popconfirm>),
          },
        ]} />
    </>
  );
}
