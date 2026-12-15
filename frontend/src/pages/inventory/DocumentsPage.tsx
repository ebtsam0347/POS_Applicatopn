import { useState } from 'react';
import { Button, DatePicker, Descriptions, Drawer, Flex, Select, Table, Typography } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { useNavigate } from '@tanstack/react-router';
import dayjs, { type Dayjs } from 'dayjs';
import { Plus } from 'lucide-react';
import { http } from '@/lib/http';
import { amount, dateOnly, dateTime } from '@/lib/format';
import { useCan } from '@/auth/ability';
import { PageHeader } from '@/components/PageHeader';
import type { Page } from '../admin/api';
import { ADJUSTMENT_LABEL, type StockDoc, type Supplier } from './api';
import { SupplierPaymentDrawer } from './SupplierPaymentDrawer';

type Kind = 'PURCHASE' | 'PURCHASE_RETURN' | 'ADJUSTMENT' | 'SUPPLIER_PAYMENT';

const META: Record<Kind, { title: string; subtitle: string; newLabel: string; permission: string; detail?: string;
  newTo?: '/inventory/purchases/new' | '/inventory/returns/new' | '/inventory/adjustments/new' }> = {
  PURCHASE: { title: 'Purchases', subtitle: 'Goods received from suppliers. Each one adds stock and what you owe.',
    newLabel: 'Receive goods', permission: 'inventory.purchases.write', detail: '/inventory/purchases', newTo: '/inventory/purchases/new' },
  PURCHASE_RETURN: { title: 'Returns to suppliers', subtitle: 'Goods sent back. Each one removes stock and reduces what you owe.',
    newLabel: 'Return goods', permission: 'inventory.purchases.write', detail: '/inventory/purchase-returns', newTo: '/inventory/returns/new' },
  ADJUSTMENT: { title: 'Stock adjustments', subtitle: 'Opening stock, damaged items, corrections and approved counts.',
    newLabel: 'New adjustment', permission: 'inventory.adjustments.write', detail: '/inventory/adjustments', newTo: '/inventory/adjustments/new' },
  SUPPLIER_PAYMENT: { title: 'Supplier payments', subtitle: 'Money paid to suppliers from cash, bank or a wallet.',
    newLabel: 'Pay a supplier', permission: 'accounting.payments.write' },
};

export function DocumentsPage({ kind }: { kind: Kind }) {
  const meta = META[kind];
  const navigate = useNavigate();
  const canNew = useCan(meta.permission);
  const [range, setRange] = useState<[Dayjs, Dayjs]>([dayjs().subtract(30, 'day'), dayjs()]);
  const [supplierId, setSupplierId] = useState<number | undefined>();
  const [page, setPage] = useState(0);
  const [open, setOpen] = useState<StockDoc | null>(null);
  const [paying, setPaying] = useState(false);
  const withSupplier = kind !== 'ADJUSTMENT';

  const suppliers = useQuery({
    queryKey: ['suppliers-all'], enabled: withSupplier,
    queryFn: async () => (await http.get<{ items: Supplier[] }>('/suppliers?size=200')).items,
  });
  const params = new URLSearchParams({ from: range[0].format('YYYY-MM-DD'), to: range[1].format('YYYY-MM-DD'), page: String(page), size: '50' });
  if (supplierId) params.set('supplierId', String(supplierId));
  const docs = useQuery({ queryKey: ['stock-docs', kind, params.toString()], queryFn: () => http.get<Page<StockDoc>>(`/inventory/documents/${kind}?${params}`) });

  return (
    <>
      <PageHeader title={meta.title} description={meta.subtitle}
        actions={canNew && <Button type="primary" icon={<Plus size={16} />}
          onClick={() => (meta.newTo ? void navigate({ to: meta.newTo }) : setPaying(true))}>{meta.newLabel}</Button>} />
      <Flex gap={8} wrap style={{ marginBottom: 16 }}>
        <DatePicker.RangePicker value={range} allowClear={false} onChange={(v) => { if (v?.[0] && v[1]) { setRange([v[0], v[1]]); setPage(0); } }} />
        {withSupplier && (
          <Select allowClear showSearch optionFilterProp="label" placeholder="All suppliers" style={{ width: 240 }} value={supplierId}
            onChange={(v) => { setSupplierId(v); setPage(0); }}
            options={(suppliers.data ?? []).map((s) => ({ value: s.id, label: s.name }))} />
        )}
      </Flex>
      <Table<StockDoc> rowKey="id" loading={docs.isLoading} dataSource={docs.data?.items ?? []} scroll={{ x: 760 }}
        onRow={(d) => ({ onClick: () => setOpen(d), style: { cursor: 'pointer' } })}
        pagination={{ current: page + 1, pageSize: 50, total: docs.data?.total ?? 0, showSizeChanger: false, onChange: (p) => setPage(p - 1), hideOnSinglePage: true }}
        columns={[
          { title: 'Date', dataIndex: 'date', width: 130, render: (d: string) => dateOnly(d) },
          { title: 'No.', dataIndex: 'number', width: 170 },
          withSupplier ? { title: 'Supplier', dataIndex: 'supplierName' }
            : { title: 'Kind', dataIndex: 'kind', render: (k: string) => ADJUSTMENT_LABEL[k] ?? k },
          kind === 'PURCHASE' ? { title: 'Their invoice', dataIndex: 'reference', render: (v: string | null) => v ?? '—' }
            : { title: kind === 'SUPPLIER_PAYMENT' ? 'Paid from' : 'Reason', dataIndex: 'notes', ellipsis: true },
          { title: kind === 'ADJUSTMENT' ? 'Value (Rs)' : 'Amount (Rs)', dataIndex: 'total', align: 'right', width: 150,
            render: (v: number) => <span className="money">{amount(v, false)}</span> },
        ]} />
      {open && <DocDrawer doc={open} detailPath={meta.detail} onClose={() => setOpen(null)} />}
      {paying && <SupplierPaymentDrawer onClose={() => setPaying(false)} />}
    </>
  );
}

function DocDrawer({ doc, detailPath, onClose }: { doc: StockDoc; detailPath?: string; onClose: () => void }) {
  const full = useQuery({
    queryKey: ['stock-doc', detailPath, doc.id], enabled: !!detailPath,
    queryFn: () => http.get<StockDoc>(`${detailPath}/${doc.id}`),
  });
  const d = full.data ?? doc;
  return (
    <Drawer open width={760} onClose={onClose} title={`${d.number} · ${dateOnly(d.date)}`} loading={!!detailPath && full.isLoading}>
      <Descriptions size="small" column={2} items={[
        ...(d.supplierName ? [{ key: 's', label: 'Supplier', children: d.supplierName }] : []),
        ...(d.reference ? [{ key: 'r', label: 'Reference', children: d.reference }] : []),
        ...(d.dueDate ? [{ key: 'due', label: 'Due', children: dateOnly(d.dueDate) }] : []),
        ...(d.notes ? [{ key: 'n', label: 'Notes', children: d.notes, span: 2 }] : []),
        { key: 'by', label: 'Entered by', children: `${d.createdBy}, ${dateTime(d.createdAt)}` },
      ]} />
      {d.lines.length > 0 && (
        <Table size="small" rowKey="lineNo" pagination={false} dataSource={d.lines} style={{ marginTop: 16 }}
          columns={[
            { title: 'Item', key: 'i', render: (_, l) => <div><div>{l.label}</div><Typography.Text type="secondary" style={{ fontSize: 12 }}>{l.sku}</Typography.Text></div> },
            { title: 'Qty', dataIndex: 'qty', align: 'right' },
            { title: 'Per piece', dataIndex: 'unitCost', align: 'right', render: (v: number) => amount(v, false) },
            { title: 'Total', dataIndex: 'total', align: 'right', render: (v: number) => <span className="money">{amount(v, false)}</span> },
          ]}
          summary={() => (
            <Table.Summary.Row>
              <Table.Summary.Cell index={0} colSpan={3}><strong>Total</strong></Table.Summary.Cell>
              <Table.Summary.Cell index={3} align="right"><strong className="money">{amount(d.total, false)}</strong></Table.Summary.Cell>
            </Table.Summary.Row>
          )} />
      )}
    </Drawer>
  );
}
