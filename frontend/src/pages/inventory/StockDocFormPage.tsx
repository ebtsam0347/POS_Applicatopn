import { useState } from 'react';
import { Alert, App, Button, Card, DatePicker, Flex, Form, Input, InputNumber, Select, Table, Typography } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate } from '@tanstack/react-router';
import dayjs, { type Dayjs } from 'dayjs';
import { Trash2 } from 'lucide-react';
import { http } from '@/lib/http';
import { errorMessage } from '@/lib/api-error';
import { amount } from '@/lib/format';
import { PageHeader } from '@/components/PageHeader';
import { VariantPicker } from '@/components/VariantPicker';
import { optionsLabel, type VariantLookup } from '../catalog/api';
import type { StockDoc, Supplier } from './api';

type Mode = 'purchase' | 'return' | 'adjustment';
type Line = { item: VariantLookup; qty: number; unitCost: number | null };

const META: Record<Mode, { title: string; subtitle: string; submit: string; back: '/inventory/purchases' | '/inventory/returns' | '/inventory/adjustments' }> = {
  purchase: { title: 'Receive goods', subtitle: 'Scan or search each item, then enter the quantity and what the supplier charges per piece.', submit: 'Save purchase', back: '/inventory/purchases' },
  return: { title: 'Return goods to supplier', subtitle: 'Price per piece is what the supplier credits you. Leave it empty to use your average cost.', submit: 'Save return', back: '/inventory/returns' },
  adjustment: { title: 'Stock adjustment', subtitle: 'Positive quantity for stock found or opening stock, negative for damaged or missing.', submit: 'Save adjustment', back: '/inventory/adjustments' },
};

export function StockDocFormPage({ mode }: { mode: Mode }) {
  const meta = META[mode];
  const { message } = App.useApp();
  const qc = useQueryClient();
  const navigate = useNavigate();
  const [supplierId, setSupplierId] = useState<number | undefined>();
  const [date, setDate] = useState<Dayjs>(dayjs());
  const [reference, setReference] = useState('');
  const [notes, setNotes] = useState('');
  const [kind, setKind] = useState<'OPENING' | 'DAMAGE' | 'CORRECTION'>('DAMAGE');
  const [lines, setLines] = useState<Line[]>([]);
  const [error, setError] = useState<string | null>(null);

  const suppliers = useQuery({
    queryKey: ['suppliers-all'], enabled: mode !== 'adjustment',
    queryFn: async () => (await http.get<{ items: Supplier[] }>('/suppliers?size=200&activeOnly=true')).items,
  });

  const add = (v: VariantLookup) => setLines((ls) => ls.some((l) => l.item.variantId === v.variantId)
    ? ls.map((l) => (l.item.variantId === v.variantId ? { ...l, qty: l.qty + (mode === 'adjustment' && kind !== 'OPENING' && l.qty < 0 ? -1 : 1) } : l))
    : [...ls, { item: v, qty: mode === 'adjustment' && kind !== 'OPENING' ? -1 : 1, unitCost: null }]);
  const set = (id: number, patch: Partial<Line>) => setLines((ls) => ls.map((l) => (l.item.variantId === id ? { ...l, ...patch } : l)));
  const total = lines.reduce((s, l) => s + (l.unitCost ?? 0) * l.qty, 0);
  const needsCost = mode === 'purchase' || (mode === 'adjustment' && kind === 'OPENING');
  const ready = lines.length > 0 && lines.every((l) => l.qty !== 0 && (!needsCost || (l.unitCost ?? 0) > 0))
    && (mode === 'adjustment' ? notes.trim() : supplierId) && (mode !== 'return' || notes.trim());

  const save = useMutation({
    mutationFn: () => {
      const body = { date: date.format('YYYY-MM-DD'), lines: lines.map((l) => ({ variantId: l.item.variantId, qty: l.qty, unitCost: l.unitCost ?? undefined })) };
      if (mode === 'purchase') return http.post<StockDoc>('/inventory/purchases', { ...body, supplierId, supplierInvoiceNo: reference || undefined, notes: notes || undefined });
      if (mode === 'return') return http.post<StockDoc>('/inventory/purchase-returns', { ...body, supplierId, reason: notes });
      return http.post<StockDoc>('/inventory/adjustments', { ...body, kind, reason: notes });
    },
    onSuccess: (d) => {
      message.success(`Saved ${d.number}`);
      void qc.invalidateQueries({ queryKey: ['stock-docs'] });
      void qc.invalidateQueries({ queryKey: ['stock'] });
      void qc.invalidateQueries({ queryKey: ['stock-value'] });
      void navigate({ to: meta.back });
    },
    onError: (e) => setError(errorMessage(e)),
  });

  return (
    <>
      <PageHeader title={meta.title} description={meta.subtitle} />
      <Card>
        {error && <Alert type="error" showIcon title={error} style={{ marginBottom: 16 }} />}
        <Form layout="vertical" requiredMark={false}>
          <Flex gap={12} wrap>
            {mode !== 'adjustment' ? (
              <Form.Item label="Supplier" style={{ width: 280 }}>
                <Select showSearch optionFilterProp="label" value={supplierId} onChange={setSupplierId} placeholder="Choose supplier"
                  options={(suppliers.data ?? []).map((s) => ({ value: s.id, label: s.name }))} />
              </Form.Item>
            ) : (
              <Form.Item label="Kind" style={{ width: 240 }}>
                <Select value={kind} onChange={(k) => { setKind(k); setLines([]); }} options={[
                  { value: 'DAMAGE', label: 'Damaged / written off' }, { value: 'CORRECTION', label: 'Correction' },
                  { value: 'OPENING', label: 'Opening stock' }]} />
              </Form.Item>
            )}
            <Form.Item label="Date" style={{ width: 170 }}>
              <DatePicker value={date} allowClear={false} onChange={(d) => d && setDate(d)} style={{ width: '100%' }} />
            </Form.Item>
            {mode === 'purchase' && (
              <Form.Item label="Supplier's invoice no." style={{ width: 200 }}>
                <Input value={reference} maxLength={60} onChange={(e) => setReference(e.target.value)} />
              </Form.Item>
            )}
            <Form.Item label={mode === 'purchase' ? 'Notes' : 'Reason (required)'} style={{ flex: 1, minWidth: 240 }}>
              <Input value={notes} maxLength={500} onChange={(e) => setNotes(e.target.value)}
                placeholder={mode === 'return' ? 'e.g. faulty zips' : mode === 'adjustment' ? 'e.g. stained in the window' : ''} />
            </Form.Item>
          </Flex>
        </Form>
        <VariantPicker onPick={add} autoFocus />
        <Table<Line> rowKey={(l) => l.item.variantId} size="small" pagination={false} dataSource={lines} style={{ marginTop: 16 }} scroll={{ x: 720 }}
          locale={{ emptyText: 'Scan or search to add items' }}
          columns={[
            { title: 'Item', key: 'i', render: (_, l) => <div><div>{l.item.productName} — {optionsLabel(l.item)}</div><Typography.Text type="secondary" style={{ fontSize: 12 }}>{l.item.sku}</Typography.Text></div> },
            {
              title: 'Qty', key: 'q', width: 120, render: (_, l) => (
                <InputNumber value={l.qty} precision={0} style={{ width: 100 }}
                  min={mode === 'adjustment' && kind !== 'OPENING' ? -100000 : 1}
                  onChange={(v) => set(l.item.variantId, { qty: Number(v) || 0 })} />
              ),
            },
            {
              title: mode === 'purchase' ? 'Cost per piece' : mode === 'return' ? 'Credit per piece' : 'Cost per piece', key: 'c', width: 160,
              render: (_, l) => (mode === 'adjustment' && kind !== 'OPENING') ? <Typography.Text type="secondary">Average cost</Typography.Text> : (
                <InputNumber value={l.unitCost ?? undefined} min={0} precision={2} style={{ width: 140 }}
                  placeholder={mode === 'return' ? 'Avg cost' : ''} onChange={(v) => set(l.item.variantId, { unitCost: v })} />
              ),
            },
            ...(needsCost || mode === 'return' ? [{
              title: 'Total', key: 't', align: 'right' as const, width: 140,
              render: (_: unknown, l: Line) => <span className="money">{l.unitCost != null ? amount(l.unitCost * l.qty, false) : '—'}</span>,
            }] : []),
            { key: 'x', width: 48, render: (_, l) => <Button type="text" aria-label="Remove" icon={<Trash2 size={16} />} onClick={() => setLines((ls) => ls.filter((x) => x.item.variantId !== l.item.variantId))} /> },
          ]} />
        <Flex justify="space-between" align="center" style={{ marginTop: 16 }}>
          <Typography.Text strong>
            {lines.reduce((n, l) => n + Math.abs(l.qty), 0)} pieces{needsCost ? ` · Rs ${amount(total, false)}` : ''}
          </Typography.Text>
          <Flex gap={8}>
            <Button onClick={() => void navigate({ to: meta.back })}>Cancel</Button>
            <Button type="primary" disabled={!ready} loading={save.isPending} onClick={() => { setError(null); save.mutate(); }}>{meta.submit}</Button>
          </Flex>
        </Flex>
      </Card>
    </>
  );
}
