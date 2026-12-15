import { useState } from 'react';
import { Button, DatePicker, Descriptions, Drawer, Flex, Input, Table, Typography } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { Link } from '@tanstack/react-router';
import { Printer, Search, ShoppingCart } from 'lucide-react';
import dayjs, { type Dayjs } from 'dayjs';
import { http } from '@/lib/http';
import { amount, dateTime, rupees } from '@/lib/format';
import { useDebounced } from '@/lib/use-debounced';
import { useCan } from '@/auth';
import { PageHeader } from '@/components/PageHeader';
import { StatusPill } from '@/components/StatusPill';
import type { Page } from '@/pages/admin/api';
import { Receipt, printReceipt } from './Receipt';
import { salesApi, type InvoiceSummary } from './api';

/** Bills of this branch: search by number, customer name or phone; open one to see it or reprint. */
export function InvoicesPage() {
  const [range, setRange] = useState<[Dayjs, Dayjs]>([dayjs(), dayjs()]);
  const [q, setQ] = useState('');
  const [page, setPage] = useState(0);
  const [openId, setOpenId] = useState<number | null>(null);
  const canSell = useCan('sales.invoices.write');
  const term = useDebounced(q);
  const params = new URLSearchParams({
    from: range[0].format('YYYY-MM-DD'), to: range[1].format('YYYY-MM-DD'), q: term, page: String(page), size: '50',
  });
  const rows = useQuery({ queryKey: ['invoices', params.toString()], queryFn: () => http.get<Page<InvoiceSummary>>(`/sales/invoices?${params}`) });
  const total = (rows.data?.items ?? []).filter((r) => r.status === 'POSTED').reduce((s, r) => s + r.total, 0);

  return (
    <>
      <PageHeader title="Bills" description="Every bill from the till in this branch. Open one to see it or print the receipt again."
        actions={canSell && <Link to="/pos"><Button type="primary" icon={<ShoppingCart size={16} />}>Open till</Button></Link>} />
      <Flex gap={12} wrap align="center" style={{ marginBottom: 16 }}>
        <DatePicker.RangePicker value={range} allowClear={false} onChange={(v) => { if (v?.[0] && v[1]) { setRange([v[0], v[1]]); setPage(0); } }} />
        <Input allowClear prefix={<Search size={16} />} placeholder="Bill number, customer name or phone" style={{ width: 320 }}
          onChange={(e) => { setQ(e.target.value); setPage(0); }} />
        <div style={{ flex: 1 }} />
        <Typography.Text type="secondary">{rows.data?.total ?? 0} bills · {rupees(total)} on this page</Typography.Text>
      </Flex>
      <Table<InvoiceSummary> rowKey="id" loading={rows.isLoading} dataSource={rows.data?.items ?? []}
        onRow={(r) => ({ onClick: () => setOpenId(r.id), style: { cursor: 'pointer' } })}
        pagination={{ current: page + 1, pageSize: 50, total: rows.data?.total ?? 0, onChange: (p) => setPage(p - 1), showSizeChanger: false }}
        columns={[
          { title: 'Bill', dataIndex: 'invoiceNo', render: (v: string) => <Typography.Text strong>{v}</Typography.Text> },
          { title: 'Time', dataIndex: 'soldAt', render: (v: string) => dateTime(v) },
          { title: 'Customer', dataIndex: 'customerName', render: (v: string | null) => v ?? <Typography.Text type="secondary">Walk-in</Typography.Text> },
          { title: 'Cashier', dataIndex: 'cashier' },
          { title: 'Paid by', dataIndex: 'paidBy', render: (v: string | null) => v ?? '—' },
          { title: 'Pieces', dataIndex: 'pieces', align: 'right' },
          { title: 'Total', dataIndex: 'total', align: 'right', render: (v: number) => <span className="money">{amount(v, false)}</span> },
          { title: '', dataIndex: 'status', render: (v: string) => (v === 'VOIDED' ? <StatusPill tone="error" size="sm">Voided</StatusPill> : null) },
        ]} />
      {openId != null && <InvoiceDrawer id={openId} onClose={() => setOpenId(null)} />}
    </>
  );
}

function InvoiceDrawer({ id, onClose }: { id: number; onClose: () => void }) {
  const inv = useQuery({ queryKey: ['invoice', id], queryFn: () => salesApi.invoice(id) });
  const i = inv.data;
  return (
    <Drawer open onClose={onClose} size={560} title={i ? `Bill ${i.invoiceNo}` : 'Bill'} loading={inv.isLoading}
      extra={i && <Button icon={<Printer size={16} />} onClick={() => printReceipt()}>Print receipt</Button>}>
      {i && (
        <Flex vertical gap={16}>
          <Descriptions size="small" column={1} bordered items={[
            { label: 'Time', children: dateTime(i.soldAt) },
            { label: 'Cashier', children: i.cashier },
            { label: 'Customer', children: i.customerName ? `${i.customerName}${i.customerPhone ? ` · ${i.customerPhone}` : ''}` : 'Walk-in' },
            ...(i.salesmanName ? [{ label: 'Salesman', children: i.salesmanName }] : []),
            ...(i.discountApprovedBy ? [{ label: 'Discount approved by', children: i.discountApprovedBy }] : []),
          ]} />
          <Table size="small" rowKey="lineNo" pagination={false} dataSource={i.lines} columns={[
            { title: 'Item', dataIndex: 'label', render: (v: string, l) => <>{v}<br /><Typography.Text type="secondary" style={{ fontSize: 12 }}>{l.sku}</Typography.Text></> },
            { title: 'Qty', dataIndex: 'qty', align: 'right' },
            { title: 'Price', dataIndex: 'unitPrice', align: 'right', render: (v: number) => amount(v, false) },
            { title: 'Discount', dataIndex: 'discount', align: 'right', render: (v: number) => (v ? amount(v, false) : '—') },
            { title: 'Total', dataIndex: 'lineTotal', align: 'right', render: (v: number) => amount(v, false) },
          ]} />
          <Descriptions size="small" column={1} bordered items={[
            { label: 'Before discount', children: rupees(i.gross) },
            { label: 'Discount', children: rupees(i.discount) },
            ...(i.roundOff ? [{ label: 'Rounding', children: rupees(i.roundOff) }] : []),
            { label: 'Total', children: <strong>{rupees(i.total)}</strong> },
            ...i.payments.map((p) => ({ label: p.methodName, children: `${rupees(p.amount)}${p.reference ? ` · ${p.reference}` : ''}` })),
            ...(i.changeDue ? [{ label: 'Change given', children: rupees(i.changeDue) }] : []),
          ]} />
          <Receipt invoice={i} />
        </Flex>
      )}
    </Drawer>
  );
}
