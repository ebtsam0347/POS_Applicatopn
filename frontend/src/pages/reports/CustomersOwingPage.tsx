import { Button, Flex, Table } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { Download, HandCoins, Printer, Users } from 'lucide-react';
import { dateOnly, rupees } from '@/lib/format';
import { downloadCsv } from '@/lib/csv';
import { PageHeader } from '@/components/PageHeader';
import { PrintFoot, ReportLetterhead } from '@/components/ReportLetterhead';
import { printSheet } from '@/lib/print';
import dayjs from 'dayjs';
import { KpiGrid } from '@/components/KpiGrid';
import { StatCard } from '@/components/StatCard';
import { StatusPill } from '@/components/StatusPill';
import { reportsApi, type CustomerOwing } from './api';

export function CustomersOwingPage() {
  const q = useQuery({ queryKey: ['report-customers-owing'], queryFn: reportsApi.customersOwing });
  const rows = q.data ?? [];
  const owed = rows.filter((r) => Number(r.owes) > 0);
  const total = owed.reduce((a, r) => a + Number(r.owes), 0);
  const over = owed.filter((r) => Number(r.creditLimit) > 0 && Number(r.owes) > Number(r.creditLimit)).length;

  return (
    <>
      <PageHeader title="Customers who owe" description="Bills sold on account and not yet paid. Take payments from the till."
        actions={rows.length > 0 && <Flex gap={8}><Button icon={<Printer size={16} />} onClick={() => printSheet('report')}>Print</Button><Button icon={<Download size={16} />} onClick={() => downloadCsv('customers-owing.csv',
          ['Customer', 'Phone', 'Owes', 'Credit limit', 'Last bill', 'Last payment'],
          rows.map((r) => [r.name, r.phone, r.owes, r.creditLimit, r.lastBill, r.lastPayment]))}>Export</Button></Flex>} />
      <div className="report-sheet">
      <ReportLetterhead printOnly title="Customers who owe" period={`As on ${dayjs().format('DD MMM YYYY')}`} />
      <KpiGrid minColumnWidth={220} style={{ marginBottom: 24 }}>
        <StatCard variant="hero" tone="primary" icon={HandCoins} label="Customers owe you" value={rupees(total)} />
        <StatCard variant="accent-border" tone={over ? 'error' : 'success'} icon={Users} label="Customers owing"
          value={owed.length} delta={over ? `${over} over their limit` : 'All within their limit'} />
      </KpiGrid>
      <Table<CustomerOwing> rowKey="customerId" loading={q.isLoading} dataSource={rows} pagination={{ pageSize: 25, hideOnSinglePage: true }}
        locale={{ emptyText: 'No customer owes anything' }} columns={[
          { title: 'Customer', dataIndex: 'name' },
          { title: 'Phone', dataIndex: 'phone', width: 150 },
          { title: 'Owes', dataIndex: 'owes', align: 'right', width: 140, sorter: (a, b) => Number(a.owes) - Number(b.owes),
            render: (v: number) => <span className="money">{Number(v) < 0 ? `Advance ${rupees(-v)}` : rupees(v)}</span> },
          { title: 'Limit', key: 'limit', width: 170, render: (_: unknown, r) => (Number(r.creditLimit) === 0 ? '—'
            : Number(r.owes) > Number(r.creditLimit) ? <StatusPill tone="error">Over {rupees(r.creditLimit)}</StatusPill>
              : rupees(r.creditLimit)) },
          { title: 'Last bill', dataIndex: 'lastBill', width: 130, render: dateOnly },
          { title: 'Last payment', dataIndex: 'lastPayment', width: 130, render: (v: string | null) => (v ? dateOnly(v) : 'Never') },
        ]} />
      <PrintFoot />
      </div>
    </>
  );
}
