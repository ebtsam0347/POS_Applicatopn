import { useState } from 'react';
import { Drawer, Flex, Input, Switch, Table, Tag, Typography } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { Boxes, Search, Shirt } from 'lucide-react';
import { http } from '@/lib/http';
import { amount, dateTime, rupees } from '@/lib/format';
import { useDebounced } from '@/lib/use-debounced';
import { PageHeader } from '@/components/PageHeader';
import { KpiGrid } from '@/components/KpiGrid';
import { StatCard } from '@/components/StatCard';
import type { Page } from '../admin/api';
import { optionsLabel } from '../catalog/api';
import { MOVEMENT_LABEL, type Movement, type StockRow } from './api';

export function StockPage() {
  const [q, setQ] = useState('');
  const [lowOnly, setLowOnly] = useState(false);
  const [inStockOnly, setInStockOnly] = useState(false);
  const [page, setPage] = useState(0);
  const [open, setOpen] = useState<StockRow | null>(null);
  const term = useDebounced(q);
  const params = new URLSearchParams({ q: term, lowOnly: String(lowOnly), inStockOnly: String(inStockOnly), page: String(page), size: '100' });
  const rows = useQuery({ queryKey: ['stock', params.toString()], queryFn: () => http.get<Page<StockRow>>(`/inventory/stock?${params}`) });
  const value = useQuery({ queryKey: ['stock-value'], queryFn: () => http.get<{ value: number }>('/inventory/stock/value') });

  return (
    <>
      <PageHeader title="Stock" description="Pieces in this branch, valued at average cost." />
      <KpiGrid minColumnWidth={230} style={{ marginBottom: 20 }}>
        <StatCard variant="accent-border" tone="primary" icon={Boxes} label="Stock value"
          value={value.data ? `Rs ${amount(value.data.value, false)}` : '—'} delta="At average cost, this branch" hoverable={false} />
        <StatCard variant="accent-border" tone={(rows.data?.items ?? []).some((r) => r.low) ? 'warning' : 'neutral'} icon={Shirt}
          label="Items shown" value={rows.data?.total ?? '—'} delta={lowOnly ? 'Running low only' : inStockOnly ? 'In stock only' : 'Every size and colour'} hoverable={false} />
      </KpiGrid>
      <Flex gap={16} wrap align="center" style={{ marginBottom: 16 }}>
        <Input allowClear prefix={<Search size={16} />} placeholder="Name, article, SKU or barcode" style={{ width: 320 }}
          onChange={(e) => { setQ(e.target.value); setPage(0); }} />
        <Flex gap={8} align="center"><Switch checked={lowOnly} onChange={(v) => { setLowOnly(v); setPage(0); }} /> Running low</Flex>
        <Flex gap={8} align="center"><Switch checked={inStockOnly} onChange={(v) => { setInStockOnly(v); setPage(0); }} /> In stock only</Flex>
      </Flex>
      <Table<StockRow> rowKey="variantId" loading={rows.isLoading} dataSource={rows.data?.items ?? []} scroll={{ x: 860 }}
        onRow={(r) => ({ onClick: () => setOpen(r), style: { cursor: 'pointer' } })}
        pagination={{ current: page + 1, pageSize: 100, total: rows.data?.total ?? 0, showSizeChanger: false,
          onChange: (p) => setPage(p - 1), hideOnSinglePage: true }}
        columns={[
          {
            title: 'Item', key: 'i', render: (_, r) => (
              <div>
                <Typography.Text strong>{r.productName}</Typography.Text>
                <Typography.Text type="secondary" style={{ display: 'block', fontSize: 13 }}>{optionsLabel(r)} · {r.sku}</Typography.Text>
              </div>
            ),
          },
          {
            title: 'In stock', dataIndex: 'qty', align: 'right', width: 120, render: (q: number, r) => (
              <Flex gap={6} justify="end" align="center">
                {r.low && <Tag color="orange">Low</Tag>}
                <Typography.Text strong type={q < 0 ? 'danger' : undefined}>{q}</Typography.Text>
              </Flex>
            ),
          },
          { title: 'Reorder at', dataIndex: 'reorderLevel', align: 'right', width: 110, render: (v: number) => v || '—' },
          { title: 'Avg cost', dataIndex: 'avgCost', align: 'right', width: 120, render: (v: number) => rupees(v) },
          { title: 'Price', dataIndex: 'price', align: 'right', width: 120, render: (v: number) => rupees(v) },
          { title: 'Value', dataIndex: 'value', align: 'right', width: 140, render: (v: number) => <span className="money">{amount(v, false)}</span> },
        ]} />
      {open && <MovementsDrawer row={open} onClose={() => setOpen(null)} />}
    </>
  );
}

function MovementsDrawer({ row, onClose }: { row: StockRow; onClose: () => void }) {
  const moves = useQuery({ queryKey: ['movements', row.variantId], queryFn: () => http.get<Movement[]>(`/inventory/stock/${row.variantId}/movements`) });
  return (
    <Drawer open width={760} onClose={onClose} title={`${row.productName} — ${optionsLabel(row)}`}>
      <Typography.Paragraph type="secondary">{row.sku} · {row.barcode} · {row.qty} in stock · average cost {rupees(row.avgCost)}</Typography.Paragraph>
      <Table<Movement> rowKey={(m) => `${m.docType}-${m.docId}-${m.occurredAt}-${m.qtyChange}`} size="small" loading={moves.isLoading}
        dataSource={moves.data ?? []} pagination={{ pageSize: 50, hideOnSinglePage: true }}
        columns={[
          { title: 'When', dataIndex: 'occurredAt', width: 170, render: (v: string) => dateTime(v) },
          { title: 'What', dataIndex: 'movementType', render: (t: string) => MOVEMENT_LABEL[t] ?? t },
          { title: 'Document', dataIndex: 'docNo' },
          { title: 'Change', dataIndex: 'qtyChange', align: 'right', render: (v: number) => <Typography.Text type={v < 0 ? 'danger' : 'success'}>{v > 0 ? `+${v}` : v}</Typography.Text> },
          { title: 'Cost', dataIndex: 'unitCost', align: 'right', render: (v: number) => rupees(v) },
          { title: 'After', dataIndex: 'qtyAfter', align: 'right' },
          { title: 'By', dataIndex: 'createdBy' },
        ]} />
    </Drawer>
  );
}
