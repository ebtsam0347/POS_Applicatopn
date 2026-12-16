import { useState } from 'react';
import { Alert, App, Button, Descriptions, Drawer, Flex, Input, InputNumber, Segmented, Select, Table, Typography } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ArrowRightLeft, PackageCheck, Trash2, X } from 'lucide-react';
import { http } from '@/lib/http';
import { errorMessage } from '@/lib/api-error';
import { dateTime, rupees } from '@/lib/format';
import { useAuth, useCan } from '@/auth';
import { PageHeader } from '@/components/PageHeader';
import { StatusPill, type StatusPillTone } from '@/components/StatusPill';
import { VariantPicker } from '@/components/VariantPicker';
import { optionsLabel, type VariantLookup } from '../catalog/api';
import type { Branch } from '../admin/api';

type Line = { id: number; lineNo: number; variantId: number; sku: string; label: string; qtySent: number; qtyReceived: number | null; unitCost: number };
type Transfer = {
  id: number; transferNo: string; fromBranchId: number; fromBranch: string; toBranchId: number; toBranch: string;
  status: 'SENT' | 'RECEIVED' | 'CANCELLED'; note: string | null; pieces: number; valueSent: number; valueReceived: number | null;
  sentAt: string; sentBy: string; receivedAt: string | null; receivedBy: string | null; receiveNote: string | null;
  cancelledAt: string | null; cancelledBy: string | null; lines: Line[];
};

const TONE: Record<Transfer['status'], StatusPillTone> = { SENT: 'warning', RECEIVED: 'success', CANCELLED: 'neutral' };
const LABEL: Record<Transfer['status'], string> = { SENT: 'On the way', RECEIVED: 'Received', CANCELLED: 'Cancelled' };

/** Stock moving between branches: what is coming in, what was sent, and sending more. */
export function TransfersPage() {
  const { user } = useAuth();
  const canWrite = useCan('inventory.transfers.write');
  const [direction, setDirection] = useState('IN');
  const [open, setOpen] = useState<number | null>(null);
  const [sending, setSending] = useState(false);
  const list = useQuery({
    queryKey: ['transfers', direction],
    queryFn: () => http.get<Transfer[]>(`/inventory/transfers?direction=${direction}`),
  });
  const waiting = (list.data ?? []).filter((t) => t.status === 'SENT' && t.toBranchId === user?.branch?.id).length;

  return (
    <>
      <PageHeader title="Stock transfers" eyebrow={user?.branch?.name}
        description="Send stock to another branch; it shows there as on the way until they count it in. Pieces that never arrive are written off."
        actions={canWrite && <Button type="primary" icon={<ArrowRightLeft size={16} />} onClick={() => setSending(true)}>Send stock</Button>} />
      <Segmented value={direction} onChange={(v) => setDirection(v as string)} style={{ marginBottom: 16 }} options={[
        { value: 'IN', label: `Coming in${direction === 'IN' && waiting ? ` · ${waiting} to receive` : ''}` },
        { value: 'OUT', label: 'Sent' },
        { value: 'ALL', label: 'All' },
      ]} />
      <Table<Transfer> rowKey="id" loading={list.isLoading} dataSource={list.data ?? []}
        onRow={(t) => ({ onClick: () => setOpen(t.id), style: { cursor: 'pointer' } })}
        pagination={{ pageSize: 25, hideOnSinglePage: true }} locale={{ emptyText: 'No transfers' }} columns={[
          { title: 'No.', dataIndex: 'transferNo', width: 160, render: (v: string) => <strong>{v}</strong> },
          { title: 'Sent', dataIndex: 'sentAt', width: 180, render: dateTime },
          { title: 'From → To', key: 'ft', render: (_, t) => `${t.fromBranch} → ${t.toBranch}` },
          { title: 'Pieces', dataIndex: 'pieces', width: 90, align: 'right' },
          { title: 'Value (cost)', dataIndex: 'valueSent', width: 140, align: 'right', render: (v: number) => <span className="money">{rupees(v)}</span> },
          { title: 'Status', dataIndex: 'status', width: 130, render: (v: Transfer['status']) => <StatusPill tone={TONE[v]}>{LABEL[v]}</StatusPill> },
        ]} />
      {open != null && <TransferDrawer id={open} onClose={() => setOpen(null)} />}
      {sending && <SendDrawer onClose={() => setSending(false)} onSent={(t) => { setSending(false); setDirection('OUT'); setOpen(t.id); }} />}
    </>
  );
}

type SendLine = { item: VariantLookup; qty: number };

function SendDrawer({ onClose, onSent }: { onClose: () => void; onSent: (t: Transfer) => void }) {
  const { user } = useAuth();
  const { message } = App.useApp();
  const qc = useQueryClient();
  const branches = useQuery({ queryKey: ['branches'], queryFn: () => http.get<Branch[]>('/branches') });
  const [to, setTo] = useState<number | undefined>();
  const [lines, setLines] = useState<SendLine[]>([]);
  const [note, setNote] = useState('');
  const [error, setError] = useState<string | null>(null);
  const add = (item: VariantLookup) => setLines((ls) => {
    const i = ls.findIndex((l) => l.item.variantId === item.variantId);
    return i >= 0 ? ls.map((l, j) => (j === i ? { ...l, qty: l.qty + 1 } : l)) : [...ls, { item, qty: 1 }];
  });
  const send = useMutation({
    mutationFn: () => http.post<Transfer>('/inventory/transfers', {
      toBranchId: to, note: note || undefined, lines: lines.map((l) => ({ variantId: l.item.variantId, qty: l.qty })),
    }),
    onSuccess: (t) => {
      message.success(`${t.transferNo} sent: ${t.pieces} pieces to ${t.toBranch}`);
      void qc.invalidateQueries({ queryKey: ['transfers'] });
      void qc.invalidateQueries({ queryKey: ['stock'] });
      onSent(t);
    },
    onError: (e) => setError(errorMessage(e)),
  });
  const pieces = lines.reduce((s, l) => s + l.qty, 0);
  const targets = (branches.data ?? []).filter((b) => b.active && b.id !== user?.branch?.id);
  return (
    <Drawer open onClose={onClose} size={640} title={`Send stock from ${user?.branch?.name ?? ''}`}
      extra={<Button type="primary" disabled={!to || !lines.length} loading={send.isPending} onClick={() => send.mutate()}>
        Send {pieces} piece{pieces === 1 ? '' : 's'}</Button>}>
      <Flex vertical gap={16}>
        {error && <Alert type="error" showIcon title={error} closable onClose={() => setError(null)} />}
        {targets.length === 0 && !branches.isLoading && (
          <Alert type="info" showIcon title="There is no other branch yet. Add one under Admin → Branches." />
        )}
        <div>
          <div style={{ fontSize: 12, marginBottom: 4 }}>To branch</div>
          <Select value={to} onChange={setTo} style={{ width: '100%' }} placeholder="Choose a branch"
            options={targets.map((b) => ({ value: b.id, label: b.name }))} />
        </div>
        <VariantPicker onPick={add} autoFocus placeholder="Scan or search items to send" />
        <Table<SendLine> rowKey={(l) => l.item.variantId} size="small" pagination={false} dataSource={lines}
          locale={{ emptyText: 'Scan or search to add items' }} columns={[
            { title: 'Item', key: 'i', render: (_, l) => <>{l.item.productName} <Typography.Text type="secondary">{optionsLabel(l.item)}</Typography.Text>
              <br /><Typography.Text type="secondary" style={{ fontSize: 12 }}>{l.item.sku}</Typography.Text></> },
            { title: 'Qty', key: 'q', width: 110, render: (_, l) => (
              <InputNumber min={1} max={9999} value={l.qty} style={{ width: '100%' }}
                onChange={(v) => setLines((ls) => ls.map((x) => (x.item.variantId === l.item.variantId ? { ...x, qty: v ?? 1 } : x)))} />) },
            { key: 'x', width: 40, render: (_, l) => (
              <Button type="text" size="small" icon={<Trash2 size={14} />} aria-label="Remove"
                onClick={() => setLines((ls) => ls.filter((x) => x.item.variantId !== l.item.variantId))} />) },
          ]} />
        <Input.TextArea rows={2} maxLength={300} value={note} placeholder="Note (optional), e.g. sent with Asif in the van"
          onChange={(e) => setNote(e.target.value)} />
      </Flex>
    </Drawer>
  );
}

function TransferDrawer({ id, onClose }: { id: number; onClose: () => void }) {
  const { user } = useAuth();
  const { message, modal } = App.useApp();
  const qc = useQueryClient();
  const canWrite = useCan('inventory.transfers.write');
  const q = useQuery({ queryKey: ['transfer', id], queryFn: () => http.get<Transfer>(`/inventory/transfers/${id}`) });
  const t = q.data;
  const [receiving, setReceiving] = useState(false);
  const [got, setGot] = useState<Record<number, number>>({});
  const [note, setNote] = useState('');
  const refresh = () => {
    void qc.invalidateQueries({ queryKey: ['transfers'] });
    void qc.invalidateQueries({ queryKey: ['transfer', id] });
    void qc.invalidateQueries({ queryKey: ['stock'] });
  };
  const receive = useMutation({
    mutationFn: () => http.post<Transfer>(`/inventory/transfers/${id}/receive`, {
      note: note || undefined, lines: t!.lines.map((l) => ({ lineId: l.id, qtyReceived: got[l.id] ?? l.qtySent })),
    }),
    onSuccess: (r) => { message.success(`${r.transferNo} received`); setReceiving(false); refresh(); },
    onError: (e) => message.error(errorMessage(e)),
  });
  const cancel = useMutation({
    mutationFn: (reason: string) => http.post<Transfer>(`/inventory/transfers/${id}/cancel`, { reason }),
    onSuccess: (r) => { message.success(`${r.transferNo} cancelled; stock is back`); refresh(); },
    onError: (e) => message.error(errorMessage(e)),
  });
  const canReceive = canWrite && t?.status === 'SENT' && t.toBranchId === user?.branch?.id;
  const canCancel = canWrite && t?.status === 'SENT' && t.fromBranchId === user?.branch?.id;
  const short = t ? t.lines.reduce((s, l) => s + (l.qtySent - (got[l.id] ?? l.qtySent)), 0) : 0;

  const askCancel = () => {
    let reason = '';
    modal.confirm({
      title: `Cancel ${t?.transferNo}?`,
      content: <Input placeholder="Why?" maxLength={300} onChange={(e) => { reason = e.target.value; }} />,
      okText: 'Cancel transfer', okButtonProps: { danger: true }, cancelText: 'Keep it',
      onOk: () => {
        if (reason.trim()) return cancel.mutateAsync(reason.trim());
        void message.warning('Write why it is cancelled');
        return Promise.reject(new Error('reason required'));
      },
    });
  };

  return (
    <Drawer open onClose={onClose} size={640} loading={q.isLoading} title={t ? `Transfer ${t.transferNo}` : 'Transfer'}
      extra={t && (
        <Flex gap={8}>
          {canCancel && <Button danger icon={<X size={16} />} onClick={askCancel}>Cancel</Button>}
          {canReceive && !receiving && <Button type="primary" icon={<PackageCheck size={16} />} onClick={() => setReceiving(true)}>Receive</Button>}
        </Flex>
      )}>
      {t && (
        <Flex vertical gap={16}>
          {t.status === 'SENT' && t.toBranchId !== user?.branch?.id && t.fromBranchId !== user?.branch?.id && (
            <Alert type="info" showIcon title={`Switch to ${t.toBranch} (bottom of the sidebar) to receive it.`} />
          )}
          <Descriptions size="small" column={1} bordered items={[
            { label: 'From → To', children: `${t.fromBranch} → ${t.toBranch}` },
            { label: 'Status', children: <StatusPill tone={TONE[t.status]}>{LABEL[t.status]}</StatusPill> },
            { label: 'Sent', children: `${dateTime(t.sentAt)} · ${t.sentBy}` },
            ...(t.receivedAt ? [{ label: 'Received', children: `${dateTime(t.receivedAt)} · ${t.receivedBy}` }] : []),
            ...(t.cancelledAt ? [{ label: 'Cancelled', children: `${dateTime(t.cancelledAt)} · ${t.cancelledBy}` }] : []),
            ...(t.note ? [{ label: 'Note', children: t.note }] : []),
            ...(t.receiveNote ? [{ label: t.status === 'CANCELLED' ? 'Reason' : 'On receiving', children: t.receiveNote }] : []),
            { label: 'Value at cost', children: <>{rupees(t.valueSent)}{t.valueReceived != null && Number(t.valueReceived) !== Number(t.valueSent)
              && <Typography.Text type="danger"> · received {rupees(t.valueReceived)}</Typography.Text>}</> },
          ]} />
          <Table<Line> rowKey="id" size="small" pagination={false} dataSource={t.lines} columns={[
            { title: 'Item', key: 'i', render: (_, l) => <>{l.label}<br /><Typography.Text type="secondary" style={{ fontSize: 12 }}>{l.sku}</Typography.Text></> },
            { title: 'Sent', dataIndex: 'qtySent', width: 70, align: 'right' },
            { title: 'Received', key: 'r', width: 120, align: 'right', render: (_, l) => (receiving
              ? <InputNumber min={0} max={l.qtySent} value={got[l.id] ?? l.qtySent} style={{ width: 90 }}
                  onChange={(v) => setGot((g) => ({ ...g, [l.id]: v ?? 0 }))} />
              : l.qtyReceived == null ? '—'
                : <span style={{ color: l.qtyReceived < l.qtySent ? 'var(--ant-color-error)' : undefined }}>{l.qtyReceived}</span>) },
          ]} />
          {receiving && (
            <Flex vertical gap={8}>
              <Typography.Text type="secondary">Count what arrived. Anything less than sent is written off as a shortage.</Typography.Text>
              <Input.TextArea rows={2} maxLength={300} value={note} placeholder="Note (optional)" onChange={(e) => setNote(e.target.value)} />
              <Flex gap={8} justify="flex-end">
                <Button onClick={() => { setReceiving(false); setGot({}); }}>Back</Button>
                <Button type="primary" loading={receive.isPending} onClick={() => (short > 0
                  ? modal.confirm({ title: `${short} piece(s) short`, content: 'They will be written off at this branch as a stock shortage.',
                      okText: 'Receive', onOk: () => receive.mutateAsync() })
                  : receive.mutate())}>
                  Receive into {t.toBranch}
                </Button>
              </Flex>
            </Flex>
          )}
        </Flex>
      )}
    </Drawer>
  );
}
