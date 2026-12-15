import { useState } from 'react';
import { Alert, App, Badge, Button, Drawer, Flex, Input, InputNumber, Popconfirm, Table, Tag, Typography } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ScanLine } from 'lucide-react';
import { http } from '@/lib/http';
import { errorMessage } from '@/lib/api-error';
import { dateTime } from '@/lib/format';
import { useCan } from '@/auth/ability';
import { PageHeader } from '@/components/PageHeader';
import type { CountLine, StockCount } from './api';

export function CountsPage() {
  const { message } = App.useApp();
  const qc = useQueryClient();
  const canStart = useCan('inventory.adjustments.write');
  const [openId, setOpenId] = useState<number | null>(null);
  const counts = useQuery({ queryKey: ['counts'], queryFn: () => http.get<StockCount[]>('/inventory/counts') });
  const start = useMutation({
    mutationFn: () => http.post<StockCount>('/inventory/counts'),
    onSuccess: (c) => { void qc.invalidateQueries({ queryKey: ['counts'] }); setOpenId(c.id); },
    onError: (e) => message.error(errorMessage(e)),
  });
  const hasOpen = counts.data?.some((c) => c.status === 'OPEN');
  return (
    <>
      <PageHeader title="Stock counts" description="Scan every piece on the shelves; a manager approves and the differences are booked."
        actions={canStart && !hasOpen && <Button type="primary" icon={<ScanLine size={16} />} loading={start.isPending} onClick={() => start.mutate()}>Start a count</Button>} />
      <Table<StockCount> rowKey="id" loading={counts.isLoading} dataSource={counts.data ?? []} pagination={false}
        onRow={(c) => ({ onClick: () => setOpenId(c.id), style: { cursor: 'pointer' } })}
        columns={[
          { title: 'Count', dataIndex: 'countNo' },
          { title: 'Started', key: 's', render: (_, c) => `${dateTime(c.createdAt)} by ${c.createdBy}` },
          { title: 'Status', dataIndex: 'status', render: (s: string) => s === 'OPEN' ? <Badge status="processing" text="Counting" /> : s === 'APPROVED' ? <Badge status="success" text="Approved" /> : <Badge status="default" text="Cancelled" /> },
          { title: 'Approved', key: 'a', render: (_, c) => (c.approvedAt ? `${dateTime(c.approvedAt)} by ${c.approvedBy}` : '—') },
        ]} />
      {openId != null && <CountDrawer id={openId} onClose={() => setOpenId(null)} />}
    </>
  );
}

function CountDrawer({ id, onClose }: { id: number; onClose: () => void }) {
  const { message } = App.useApp();
  const qc = useQueryClient();
  const canCount = useCan('inventory.adjustments.write');
  const canApprove = useCan('inventory.counts.approve');
  const [code, setCode] = useState('');
  const [error, setError] = useState<string | null>(null);
  const count = useQuery({ queryKey: ['count', id], queryFn: () => http.get<StockCount>(`/inventory/counts/${id}`) });
  const update = (c: StockCount) => { qc.setQueryData(['count', id], c); void qc.invalidateQueries({ queryKey: ['counts'] }); };

  const scan = useMutation({
    mutationFn: (body: Record<string, unknown>) => http.post<StockCount>(`/inventory/counts/${id}/scan`, body),
    onSuccess: (c) => { update(c); setError(null); },
    onError: (e) => setError(errorMessage(e)),
  });
  const act = useMutation({
    mutationFn: (op: 'approve' | 'cancel') => http.post<StockCount>(`/inventory/counts/${id}/${op}`),
    onSuccess: (c) => { update(c); message.success(c.status === 'APPROVED' ? 'Approved — differences booked' : 'Cancelled'); void qc.invalidateQueries({ queryKey: ['stock'] }); },
    onError: (e) => setError(errorMessage(e)),
  });

  const c = count.data;
  const open = c?.status === 'OPEN';
  const diffs = c?.lines.filter((l) => l.difference !== 0).length ?? 0;
  return (
    <Drawer open width={820} onClose={onClose} loading={count.isLoading} title={c ? `${c.countNo}` : 'Count'}
      footer={open && (
        <Flex justify="space-between">
          {canCount && <Popconfirm title="Cancel this count?" onConfirm={() => act.mutate('cancel')}><Button>Cancel count</Button></Popconfirm>}
          {canApprove && (
            <Popconfirm title="Approve this count?" description={`${diffs} item(s) will be adjusted to the counted quantity.`} onConfirm={() => act.mutate('approve')}>
              <Button type="primary" loading={act.isPending}>Approve</Button>
            </Popconfirm>
          )}
        </Flex>
      )}>
      {error && <Alert type="error" showIcon title={error} style={{ marginBottom: 12 }} />}
      {open && canCount && (
        <Input size="large" autoFocus prefix={<ScanLine size={18} />} placeholder="Scan a barcode — each scan adds one piece"
          value={code} onChange={(e) => setCode(e.target.value)}
          onPressEnter={() => { if (code.trim()) { scan.mutate({ code: code.trim() }); setCode(''); } }} style={{ marginBottom: 16 }} />
      )}
      {c && !open && <Alert style={{ marginBottom: 16 }} showIcon type={c.status === 'APPROVED' ? 'success' : 'info'}
        title={c.status === 'APPROVED' ? `Approved by ${c.approvedBy}` : 'Cancelled'} />}
      <Table<CountLine> rowKey="variantId" size="small" dataSource={c?.lines ?? []} pagination={false}
        locale={{ emptyText: 'Nothing counted yet' }}
        columns={[
          { title: 'Item', key: 'i', render: (_, l) => <div><div>{l.label}</div><Typography.Text type="secondary" style={{ fontSize: 12 }}>{l.sku}</Typography.Text></div> },
          {
            title: 'Counted', key: 'c', width: 120, render: (_, l) => open && canCount ? (
              <InputNumber min={0} precision={0} defaultValue={l.countedQty} key={`${l.variantId}-${l.countedQty}`} style={{ width: 90 }}
                onBlur={(e) => { const n = Number(e.target.value); if (!Number.isNaN(n) && n !== l.countedQty) scan.mutate({ variantId: l.variantId, countedQty: n }); }} />
            ) : l.countedQty,
          },
          { title: 'System', dataIndex: 'systemQty', align: 'right', width: 90 },
          { title: 'Difference', dataIndex: 'difference', align: 'right', width: 110, render: (d: number) => d === 0 ? <Tag>OK</Tag> : <Tag color={d < 0 ? 'red' : 'blue'}>{d > 0 ? `+${d}` : d}</Tag> },
        ]} />
    </Drawer>
  );
}
