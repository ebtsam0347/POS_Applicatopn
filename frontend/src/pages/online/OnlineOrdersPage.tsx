import { useState } from 'react';
import { Alert, Descriptions, Drawer, Flex, Input, Segmented, Table, Typography } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { Search } from 'lucide-react';
import { dateTime, rupees } from '@/lib/format';
import { useDebounced } from '@/lib/use-debounced';
import { PageHeader } from '@/components/PageHeader';
import { StatusPill, type StatusPillTone } from '@/components/StatusPill';
import { onlineApi, STATUS_LABEL, type OnlineOrder, type OrderStatus } from './api';

const TONE: Record<OrderStatus, StatusPillTone> = { OPEN: 'warning', FULFILLED: 'success', CANCELLED: 'neutral', RETURNED: 'error' };
const money = (v: number) => <span className="money">{rupees(v)}</span>;

/** Orders from the Shopify store, as the sync has seen them. */
export function OnlineOrdersPage() {
  const [status, setStatus] = useState('OPEN');
  const [q, setQ] = useState('');
  const [page, setPage] = useState(0);
  const [open, setOpen] = useState<number | null>(null);
  const term = useDebounced(q, 300);
  const list = useQuery({
    queryKey: ['online-orders', status, term, page],
    queryFn: () => onlineApi.orders(status, term, page),
    refetchInterval: 60_000,
  });
  const c = list.data?.counts;

  return (
    <>
      <PageHeader title="Online orders"
        description="Orders from urbangridpk.com. Orders to pack hold their stock; when Shopify marks one fulfilled it becomes a sale here." />
      <Flex gap={8} wrap style={{ marginBottom: 16 }}>
        <Segmented value={status} onChange={(v) => { setStatus(v as string); setPage(0); }} options={[
          { value: 'OPEN', label: `To pack${c ? ` · ${c.open}` : ''}` },
          { value: 'FULFILLED', label: `Delivered${c ? ` · ${c.fulfilled}` : ''}` },
          { value: 'RETURNED', label: `Returned${c ? ` · ${c.returned}` : ''}` },
          { value: 'CANCELLED', label: `Cancelled${c ? ` · ${c.cancelled}` : ''}` },
          { value: 'ATTENTION', label: `Needs a look${c ? ` · ${c.attention}` : ''}` },
          { value: '', label: 'All' },
        ]} />
        <Input allowClear prefix={<Search size={14} />} placeholder="Order no., name, phone, city" style={{ width: 260 }}
          value={q} onChange={(e) => { setQ(e.target.value); setPage(0); }} />
      </Flex>
      <Table<OnlineOrder> rowKey="id" loading={list.isLoading} dataSource={list.data?.items ?? []}
        onRow={(o) => ({ onClick: () => setOpen(o.id), style: { cursor: 'pointer' } })}
        pagination={{ current: page + 1, pageSize: 25, total: list.data?.total ?? 0, hideOnSinglePage: true,
          onChange: (p) => setPage(p - 1) }}
        locale={{ emptyText: 'No orders here' }}
        columns={[
          { title: 'Order', dataIndex: 'orderName', width: 110, render: (v: string) => <strong>{v}</strong> },
          { title: 'Placed', dataIndex: 'placedAt', width: 180, render: dateTime },
          { title: 'Customer', key: 'c', render: (_, o) => <>{o.customerName ?? '—'}{o.city && <Typography.Text type="secondary"> · {o.city}</Typography.Text>}
            {o.attention && <div style={{ fontSize: 12, color: 'var(--ant-color-warning-text)' }}>{o.attention}</div>}</> },
          { title: 'Pieces', dataIndex: 'pieces', align: 'right', width: 80 },
          { title: 'Payment', dataIndex: 'paymentKind', width: 110, render: (v: string) => (v === 'COD' ? 'Cash on delivery' : 'Paid online') },
          { title: 'Total', dataIndex: 'total', align: 'right', width: 120, render: money },
          { title: 'Status', dataIndex: 'status', width: 120, render: (v: OrderStatus) => <StatusPill tone={TONE[v]}>{STATUS_LABEL[v]}</StatusPill> },
        ]} />
      <OrderDrawer id={open} onClose={() => setOpen(null)} />
    </>
  );
}

function OrderDrawer({ id, onClose }: { id: number | null; onClose: () => void }) {
  const q = useQuery({ queryKey: ['online-order', id], queryFn: () => onlineApi.order(id!), enabled: id != null });
  const d = q.data;
  return (
    <Drawer open={id != null} onClose={onClose} size={620} title={d ? `Order ${d.order.orderName}` : 'Order'}
      extra={d && <StatusPill tone={TONE[d.order.status]}>{STATUS_LABEL[d.order.status]}</StatusPill>}>
      {d && (
        <Flex vertical gap={16}>
          {d.order.attention && <Alert type="warning" showIcon title={d.order.attention} />}
          <Descriptions size="small" column={1} bordered items={[
            { label: 'Customer', children: <>{d.order.customerName ?? '—'}{d.phone && <> · {d.phone}</>}</> },
            { label: 'Address', children: [d.address, d.order.city].filter(Boolean).join(', ') || '—' },
            { label: 'Payment', children: <>{d.order.paymentKind === 'COD' ? 'Cash on delivery' : 'Paid online'}{d.gateway && <> · {d.gateway}</>}</> },
            { label: 'Placed', children: dateTime(d.order.placedAt) },
            { label: 'Delivered', children: d.order.fulfilledAt ? <>{dateTime(d.order.fulfilledAt)} · sale {d.order.saleNo} · entry {d.saleEntryNo}</> : '—' },
            ...(d.returnedAt ? [{ label: 'Returned', children: <>{dateTime(d.returnedAt)} · entry {d.returnEntryNo}</> }] : []),
            ...(d.cancelledAt && d.order.status === 'CANCELLED' ? [{ label: 'Cancelled', children: dateTime(d.cancelledAt) }] : []),
          ]} />
          <Table rowKey="id" size="small" pagination={false} dataSource={d.lines} columns={[
            { title: 'Item', key: 't', render: (_, l) => <>{l.title}<br /><Typography.Text type="secondary" style={{ fontSize: 12 }}>
              {l.sku ?? 'no SKU'}{l.variantId == null && ' · not in POS catalog'}</Typography.Text></> },
            { title: 'Qty', dataIndex: 'qty', align: 'right', width: 60 },
            { title: 'Price', dataIndex: 'unitPrice', align: 'right', width: 110, render: money },
            { title: 'Discount', dataIndex: 'discount', align: 'right', width: 100, render: (v: number) => (Number(v) ? money(v) : '') },
          ]} />
          <Descriptions size="small" column={1} items={[
            { label: 'Items at full price', children: money(d.subtotal) },
            { label: 'Discounts', children: Number(d.discount) ? `− ${rupees(d.discount)}` : '—' },
            { label: 'Delivery charge', children: money(d.shipping) },
            { label: 'Order total', children: <strong>{money(d.order.total)}</strong> },
            ...(d.order.status === 'FULFILLED' ? [{ label: 'Cost of the items', children: money(d.costTotal) }] : []),
          ]} />
        </Flex>
      )}
    </Drawer>
  );
}
