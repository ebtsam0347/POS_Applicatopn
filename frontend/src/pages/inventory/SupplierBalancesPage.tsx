import { useState } from 'react';
import { Button, DatePicker, Drawer, Flex, Switch, Table, Typography } from 'antd';
import { useQuery } from '@tanstack/react-query';
import dayjs, { type Dayjs } from 'dayjs';
import { Download } from 'lucide-react';
import { http } from '@/lib/http';
import { amount, dateOnly, rupees } from '@/lib/format';
import { downloadCsv } from '@/lib/csv';
import { useCan } from '@/auth/ability';
import { PageHeader } from '@/components/PageHeader';
import { SupplierPaymentDrawer } from './SupplierPaymentDrawer';
import type { SupplierBalance } from './api';

type Statement = {
  supplierId: number; name: string; from: string; to: string; opening: number; closing: number;
  rows: { date: string; entryNo: string; sourceType: string; narration: string; debit: number; credit: number; balance: number }[];
};

export function SupplierBalancesPage() {
  const [nonZero, setNonZero] = useState(true);
  const [open, setOpen] = useState<SupplierBalance | null>(null);
  const balances = useQuery({ queryKey: ['supplier-balances', nonZero], queryFn: () => http.get<SupplierBalance[]>(`/suppliers/balances?nonZeroOnly=${nonZero}`) });
  const total = (balances.data ?? []).reduce((s, b) => s + b.balance, 0);
  return (
    <>
      <PageHeader title="What we owe suppliers" description={`Total ${rupees(total)}`} />
      <Flex gap={8} align="center" style={{ marginBottom: 16 }}><Switch checked={nonZero} onChange={setNonZero} /> Only suppliers with a balance</Flex>
      <Table<SupplierBalance> rowKey="supplierId" loading={balances.isLoading} dataSource={balances.data ?? []} pagination={false}
        onRow={(b) => ({ onClick: () => setOpen(b), style: { cursor: 'pointer' } })}
        columns={[
          { title: 'Supplier', dataIndex: 'name' },
          { title: 'Phone', dataIndex: 'phone', render: (v: string | null) => v ?? '—' },
          { title: 'Owed (Rs)', dataIndex: 'balance', align: 'right', render: (v: number) => <Typography.Text className="money" type={v < 0 ? 'success' : undefined}>{v < 0 ? `${amount(-v, false)} advance` : amount(v, false)}</Typography.Text> },
        ]} />
      {open && <StatementDrawer supplier={open} onClose={() => setOpen(null)} />}
    </>
  );
}

function StatementDrawer({ supplier, onClose }: { supplier: SupplierBalance; onClose: () => void }) {
  const canPay = useCan('accounting.payments.write');
  const [paying, setPaying] = useState(false);
  const [range, setRange] = useState<[Dayjs, Dayjs]>([dayjs().subtract(3, 'month'), dayjs()]);
  const st = useQuery({
    queryKey: ['supplier-statement', supplier.supplierId, range[0].format('YYYY-MM-DD'), range[1].format('YYYY-MM-DD')],
    queryFn: () => http.get<Statement>(`/suppliers/${supplier.supplierId}/statement?from=${range[0].format('YYYY-MM-DD')}&to=${range[1].format('YYYY-MM-DD')}`),
  });
  const s = st.data;
  return (
    <Drawer open width={820} onClose={onClose} title={`${supplier.name} — statement`}
      extra={<Flex gap={8}>
        {s && <Button icon={<Download size={16} />} onClick={() => downloadCsv(`statement-${supplier.name}.csv`, ['Date', 'Entry', 'Details', 'Paid / returned', 'Bought', 'Balance'],
          [['', '', 'Opening balance', '', '', s.opening], ...s.rows.map((r) => [r.date, r.entryNo, r.narration, r.debit || '', r.credit || '', r.balance])])}>Export</Button>}
        {canPay && <Button type="primary" onClick={() => setPaying(true)}>Pay</Button>}
      </Flex>}>
      <DatePicker.RangePicker value={range} allowClear={false} onChange={(v) => v?.[0] && v[1] && setRange([v[0], v[1]])} style={{ marginBottom: 16 }} />
      <Table size="small" rowKey={(r) => `${r.entryNo}-${r.debit}-${r.credit}`} loading={st.isLoading} dataSource={s?.rows ?? []} pagination={false}
        title={() => s && <Typography.Text>Opening balance: <strong>{rupees(s.opening)}</strong></Typography.Text>}
        footer={() => s && <Typography.Text>Closing balance: <strong>{rupees(s.closing)}</strong></Typography.Text>}
        columns={[
          { title: 'Date', dataIndex: 'date', width: 120, render: (d: string) => dateOnly(d) },
          { title: 'Details', dataIndex: 'narration' },
          { title: 'Paid / returned', dataIndex: 'debit', align: 'right', render: (v: number) => amount(v) },
          { title: 'Bought', dataIndex: 'credit', align: 'right', render: (v: number) => amount(v) },
          { title: 'Balance', dataIndex: 'balance', align: 'right', render: (v: number) => <span className="money">{amount(v, false)}</span> },
        ]} />
      {paying && <SupplierPaymentDrawer supplierId={supplier.supplierId} onClose={() => setPaying(false)} />}
    </Drawer>
  );
}
