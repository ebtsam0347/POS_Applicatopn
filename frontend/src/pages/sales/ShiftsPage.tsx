import { useState } from 'react';
import { Drawer, Table, Typography } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { http } from '@/lib/http';
import { amount, dateTime } from '@/lib/format';
import { PageHeader } from '@/components/PageHeader';
import { StatusPill } from '@/components/StatusPill';
import { SummaryBody } from './ShiftPanels';
import { salesApi, type Shift } from './api';

/** Recent shifts with their cash count. Managers see every cashier; cashiers their own. */
export function ShiftsPage() {
  const [openId, setOpenId] = useState<number | null>(null);
  const rows = useQuery({ queryKey: ['shifts'], queryFn: () => http.get<Shift[]>('/sales/shifts?limit=100') });
  return (
    <>
      <PageHeader title="Shifts" description="Each cashier's drawer: opening float, cash counted at close and any shortage." />
      <Table<Shift> rowKey="id" loading={rows.isLoading} dataSource={rows.data ?? []} pagination={{ pageSize: 50, hideOnSinglePage: true }}
        onRow={(r) => ({ onClick: () => setOpenId(r.id), style: { cursor: 'pointer' } })}
        columns={[
          { title: 'Shift', dataIndex: 'shiftNo', render: (v: string) => <Typography.Text strong>{v}</Typography.Text> },
          { title: 'Cashier', dataIndex: 'cashierName' },
          { title: 'Opened', dataIndex: 'openedAt', render: (v: string) => dateTime(v) },
          { title: 'Closed', dataIndex: 'closedAt', render: (v: string | null) => (v ? dateTime(v) : <StatusPill tone="success" size="sm">Open</StatusPill>) },
          { title: 'Float', dataIndex: 'openingCash', align: 'right', render: (v: number) => amount(v, false) },
          { title: 'Counted', dataIndex: 'countedCash', align: 'right', render: (v: number | null) => (v == null ? '—' : amount(v, false)) },
          {
            title: 'Difference', dataIndex: 'difference', align: 'right',
            render: (v: number | null) => (v == null ? '—' : v === 0 ? <StatusPill tone="success" size="sm">Matches</StatusPill>
              : <StatusPill tone={v < 0 ? 'error' : 'warning'} size="sm">{v < 0 ? 'Short' : 'Over'} {amount(Math.abs(v), false)}</StatusPill>),
          },
        ]} />
      {openId != null && <ShiftSummaryDrawer id={openId} onClose={() => setOpenId(null)} />}
    </>
  );
}

function ShiftSummaryDrawer({ id, onClose }: { id: number; onClose: () => void }) {
  const s = useQuery({ queryKey: ['shift-summary', id], queryFn: () => salesApi.summary(id) });
  return (
    <Drawer open onClose={onClose} size={520} title={s.data ? `Shift ${s.data.shift.shiftNo}` : 'Shift'} loading={s.isLoading}>
      {s.data && <SummaryBody s={s.data} />}
    </Drawer>
  );
}
