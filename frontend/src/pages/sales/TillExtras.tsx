import { useState } from 'react';
import { Alert, App, Button, Dropdown, Flex, Input, InputNumber, Modal, Select, Spin, Typography, type MenuProps } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { HandCoins, PauseCircle, PlayCircle, Undo2 } from 'lucide-react';
import { http } from '@/lib/http';
import { errorMessage } from '@/lib/api-error';
import { rupees } from '@/lib/format';
import { useDebounced } from '@/lib/use-debounced';
import type { Page } from '@/pages/admin/api';
import { ReturnDone, ReturnDrawer } from './Returns';
import { salesApi, type Customer, type Invoice, type SaleReturn, type Till } from './api';

// ------------------------------------------------------------------ returns from the till

/** Find the bill (type or scan the barcode on the receipt), then take pieces back. */
export function TillReturnButton() {
  const [open, setOpen] = useState(false);
  const [no, setNo] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [invoice, setInvoice] = useState<Invoice | null>(null);
  const [done, setDone] = useState<SaleReturn | null>(null);

  const find = async () => {
    if (!no.trim()) return;
    setBusy(true);
    setError(null);
    try {
      const hits = (await salesApi.findBill(no)).items;
      const exact = hits.find((h) => h.invoiceNo.toUpperCase() === no.trim().toUpperCase()) ?? (hits.length === 1 ? hits[0] : null);
      if (!exact) {
        setError(hits.length ? 'More than one bill matches; type the full bill number.' : 'No bill with that number.');
        return;
      }
      setInvoice(await salesApi.invoice(exact.id));
      setOpen(false);
      setNo('');
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <Button icon={<Undo2 size={16} />} onClick={() => setOpen(true)}>Return</Button>
      <Modal open={open} title="Return or exchange" okText="Find bill" onOk={() => void find()} confirmLoading={busy}
        onCancel={() => { setOpen(false); setError(null); }} destroyOnHidden width={440}>
        <Typography.Paragraph type="secondary">Scan the barcode on the customer's receipt or type the bill number.</Typography.Paragraph>
        {error && <Alert type="error" showIcon title={error} style={{ marginBottom: 12 }} />}
        <Input autoFocus size="large" placeholder="e.g. MAIN-INV-000123" value={no} onChange={(e) => setNo(e.target.value)} onPressEnter={() => void find()} />
      </Modal>
      {invoice && (
        <ReturnDrawer invoice={invoice} open onClose={() => setInvoice(null)}
          onDone={(r) => { setInvoice(null); setDone(r); }} />
      )}
      <ReturnDone ret={done} onClose={() => setDone(null)} />
    </>
  );
}

// ------------------------------------------------------------------ customer pays their account

export function TakePaymentButton({ till }: { till: Till }) {
  const { message } = App.useApp();
  const [open, setOpen] = useState(false);
  const [q, setQ] = useState('');
  const term = useDebounced(q, 250);
  const [customerId, setCustomerId] = useState<number | undefined>();
  const [method, setMethod] = useState('CASH');
  const [amt, setAmt] = useState<number | null>(null);
  const [reference, setReference] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const found = useQuery({
    queryKey: ['customers', 'pay', term],
    queryFn: () => http.get<Page<Customer>>(`/customers?size=10&q=${encodeURIComponent(term)}`),
    enabled: open && term.trim().length >= 2,
  });
  const balance = useQuery({
    queryKey: ['customer-balance', customerId],
    queryFn: () => salesApi.customerBalance(customerId!),
    enabled: open && !!customerId,
  });
  const methods = till.paymentMethods.filter((m) => ['CASH', 'CARD', 'WALLET', 'BANK'].includes(m.kind));
  const reset = () => { setCustomerId(undefined); setAmt(null); setReference(''); setError(null); setQ(''); };

  const save = async () => {
    if (!customerId || !amt) return;
    setBusy(true);
    setError(null);
    try {
      const r = await salesApi.receive({ customerId, methodCode: method, amount: amt, reference: reference || undefined });
      message.success(`${r.receiptNo}: ${rupees(r.amount)} received from ${r.customerName}. Still owes ${rupees(r.stillOwes)}.`);
      setOpen(false);
      reset();
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <Button icon={<HandCoins size={16} />} onClick={() => setOpen(true)}>Take payment</Button>
      <Modal open={open} title="Customer pays their account" okText="Receive" onOk={() => void save()} confirmLoading={busy}
        okButtonProps={{ disabled: !customerId || !amt }} onCancel={() => { setOpen(false); reset(); }} destroyOnHidden width={460}>
        <Flex vertical gap={12}>
          {error && <Alert type="error" showIcon title={error} />}
          <Select showSearch filterOption={false} placeholder="Customer name or phone" value={customerId} onSearch={setQ}
            onChange={(v) => { setCustomerId(v); setAmt(null); }}
            notFoundContent={term.length >= 2 ? (found.isFetching ? <Spin size="small" /> : 'No match') : 'Type a name or phone'}
            options={(found.data?.items ?? []).map((c) => ({ value: c.id, label: c.phone ? `${c.name} · ${c.phone}` : c.name }))} />
          {balance.data && (
            <Flex justify="space-between">
              <Typography.Text type="secondary">Owes</Typography.Text>
              <Typography.Text strong style={{ fontSize: 18 }}>{rupees(balance.data.owes)}</Typography.Text>
            </Flex>
          )}
          <Select value={method} onChange={setMethod} options={methods.map((m) => ({ value: m.code, label: m.name }))} />
          <InputNumber size="large" min={1} max={balance.data?.owes || undefined} precision={0} prefix="Rs" placeholder="Amount"
            value={amt} onChange={setAmt} style={{ width: '100%' }} />
          {balance.data && balance.data.owes > 0 && (
            <Button size="small" style={{ alignSelf: 'flex-start' }} onClick={() => setAmt(balance.data!.owes)}>All of it</Button>
          )}
          {method !== 'CASH' && <Input placeholder="Reference (transaction ID)" maxLength={60} value={reference} onChange={(e) => setReference(e.target.value)} />}
        </Flex>
      </Modal>
    </>
  );
}

// ------------------------------------------------------------------ held bills

export type HeldBill<T> = { id: string; heldAt: string; label: string; total: number; cart: T };

function storageKey(userId: number) {
  return `pos.held.${userId}`;
}

export function loadHeld<T>(userId: number): HeldBill<T>[] {
  try {
    const raw = localStorage.getItem(storageKey(userId));
    const v: unknown = raw ? JSON.parse(raw) : [];
    return Array.isArray(v) ? (v as HeldBill<T>[]) : [];
  } catch {
    return [];
  }
}

export function saveHeld<T>(userId: number, list: HeldBill<T>[]) {
  try {
    localStorage.setItem(storageKey(userId), JSON.stringify(list));
  } catch {
    // storage full or blocked: holding is a convenience, the bill is still on screen
  }
}

export function HoldButtons<T>({ held, canHold, onHold, onRecall }: {
  held: HeldBill<T>[]; canHold: boolean; onHold: () => void; onRecall: (h: HeldBill<T>) => void;
}) {
  const items: MenuProps['items'] = held.map((h) => ({
    key: h.id,
    label: <Flex justify="space-between" gap={16} style={{ minWidth: 260 }}><span>{h.label}</span><span>{rupees(h.total)}</span></Flex>,
  }));
  return (
    <>
      <Button icon={<PauseCircle size={16} />} disabled={!canHold} onClick={onHold}>Hold · F4</Button>
      <Dropdown disabled={!held.length} trigger={['click']} menu={{ items, onClick: ({ key }) => {
        const h = held.find((x) => x.id === key);
        if (h) onRecall(h);
      } }}>
        <Button icon={<PlayCircle size={16} />} disabled={!held.length}>Held ({held.length})</Button>
      </Dropdown>
    </>
  );
}
