import { useCallback, useEffect, useMemo, useRef, useState, type RefObject } from 'react';
import {
  Alert, App, AutoComplete, Avatar, Button, Flex, Form, Input, InputNumber, Modal, Popover, Segmented, Select, Spin,
  Tooltip, Typography, theme as antdTheme,
} from 'antd';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from '@tanstack/react-router';
import {
  ArrowLeft, Banknote, MonitorSmartphone, Volume2, VolumeX, Barcode, Clock, CreditCard, HandCoins, Layers, MessageCircle, Minus, Percent, Phone, Plus,
  Printer, ReceiptText, Star, Trash2, UserPlus, UserRound, X,
} from 'lucide-react';
import dayjs from 'dayjs';
import { useAuth, useCan } from '@/auth';
import { http } from '@/lib/http';
import { ApiError, errorMessage } from '@/lib/api-error';
import { amount, rupees, shortAmount } from '@/lib/format';
import { useDebounced } from '@/lib/use-debounced';
import { KbdHint } from '@/components/KbdHint';
import { IdleLock } from '@/components/IdleLock';
import { ShopMark } from '@/components/ShopMark';
import { initialsFrom, primaryRoleLabel } from '@/surfaces/shell/Topbar/UserMenu';
import { optionsLabel, type VariantLookup } from '@/pages/catalog/api';
import type { Page } from '@/pages/admin/api';
import { OpenShiftCard, ShiftDrawer, SummaryBody } from './ShiftPanels';
import { ManagerApproval } from './ManagerApproval';
import { Receipt, printReceipt } from './Receipt';
import { WhatsAppButton } from './WhatsApp';
import { OfflineBar } from './OfflineBar';
import { EmptyBill, MethodPicker, PaidCard, TotalDisplay } from './TillParts';
import { openCustomerScreen, useDisplayFeed } from './display';
import { ShiftPulse } from './TillPulse';
import { beep, chime, setSoundOn, soundOn } from '@/lib/sound';
import { VariantPicker, type QuickItem } from './TillPicker';
import { isOffline, keepSale, lookupOffline, nextOfflineRef, useCatalogCopy, useOfflineQueue, type OfflineQueue } from './offline';
import { HoldButtons, TakePaymentButton, TillReturnButton, loadHeld, saveHeld, type HeldBill } from './TillExtras';
import { round2, roundTo, salesApi, type Customer, type Invoice, type ShiftSummary, type Till } from './api';

const { useToken } = antdTheme;

type CartLine = { key: string; item: VariantLookup; qty: number; discPercent?: number; discAmount?: number };
type Discount = { percent?: number; amount?: number };
type PayRow = { code: string; amount: number | null; reference?: string };
type HeldCart = { lines: CartLine[]; billDisc: Discount; customer: Customer | null; salesmanId?: number };

const newKey = () => (crypto.randomUUID ? crypto.randomUUID() : `${Date.now()}-${Math.random()}`);

function lineDiscount(l: CartLine): number {
  const gross = l.item.price * l.qty;
  if (l.discAmount) return Math.min(round2(l.discAmount), gross);
  if (l.discPercent) return Math.min(round2((gross * l.discPercent) / 100), gross);
  return 0;
}

/** The till: scan, bill, take payment, print. Full screen, keyboard first (F2 scan, F8 pay, Esc clear). */
export function TillPage() {
  const { token } = useToken();
  const { user } = useAuth();
  const qc = useQueryClient();
  const till = useQuery({ queryKey: ['till'], queryFn: salesApi.till });

  if (till.isLoading) {
    return <Flex align="center" justify="center" style={{ height: '100dvh' }}><Spin size="large" /></Flex>;
  }
  // Once loaded, the till stays on screen even if a later refresh fails (offline selling).
  if (!till.data) {
    return <Alert type="error" showIcon title={errorMessage(till.error)} style={{ margin: 24 }} />;
  }
  return (
    <div className="till-screen" style={{ background: token.colorBgLayout, color: token.colorText }}>
      <TillBody till={till.data} userName={user?.fullName ?? ''} role={user ? primaryRoleLabel(user.roles) : ''}
        refresh={() => void qc.invalidateQueries({ queryKey: ['till'] })} />
      <IdleLock />
    </div>
  );
}

function TillBody({ till, userName, role, refresh }: { till: Till; userName: string; role: string; refresh: () => void }) {
  const [shiftOpen, setShiftOpen] = useState(false);
  const [closed, setClosed] = useState<ShiftSummary | null>(null);
  const { user } = useAuth();
  const { message } = App.useApp();
  const qc = useQueryClient();
  const offline = useOfflineQueue(user?.id, useCallback((inv: Invoice, ref: string) => {
    message.success(`Offline sale ${ref} is now bill ${inv.invoiceNo}`);
    void qc.invalidateQueries({ queryKey: ['shift-summary'] });
  }, [message, qc]));
  return (
    <>
      <TillHeader till={till} userName={userName} role={role} onShift={() => setShiftOpen(true)} />
      <OfflineBar offline={offline} />
      {till.shift ? <Register till={till} offline={offline} /> : <OpenShiftCard onOpened={refresh} />}
      <ShiftDrawer till={till} open={shiftOpen} waiting={offline.queue.length} onClose={() => setShiftOpen(false)}
        onClosed={(s) => { setShiftOpen(false); setClosed(s); refresh(); }} />
      <Modal open={!!closed} title={`Shift ${closed?.shift.shiftNo} closed`} footer={<Button type="primary" onClick={() => setClosed(null)}>Done</Button>}
        onCancel={() => setClosed(null)} width={560}>
        {closed && <SummaryBody s={closed} />}
      </Modal>
    </>
  );
}

function TillHeader({ till, userName, role, onShift }: { till: Till; userName: string; role: string; onShift: () => void }) {
  const { token } = useToken();
  const { user } = useAuth();
  const branchId = user?.branch?.id ?? 0;
  const [sound, setSound] = useState(soundOn);
  const canReceive = useCan('sales.receipts.write');
  return (
    <header style={{
      display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 12, padding: '10px 20px', minHeight: 60, flexShrink: 0,
      background: 'var(--app-topbar-bg)', borderBottom: '1px solid var(--app-topbar-border)', color: 'var(--app-topbar-text)',
    }}>
      <Tooltip title="Back office">
        <Link to="/" aria-label="Back office" style={{ color: 'inherit', display: 'inline-flex' }}><ArrowLeft size={18} /></Link>
      </Tooltip>
      <ShopMark size={36} />
      <span style={{ display: 'flex', flexDirection: 'column', lineHeight: 1.2, userSelect: 'none' }}>
        <span style={{ fontSize: 15, fontWeight: 600, color: token.colorTextHeading }}>{till.shop.name}</span>
        <span style={{ fontSize: 12, color: 'var(--app-topbar-text-muted)' }}>Till · {till.branchName}</span>
      </span>
      <span aria-hidden style={{ width: 1, height: 24, background: 'var(--app-topbar-border)', margin: '0 4px' }} />
      {till.shift && (
        <span style={{ fontSize: 13, color: 'var(--app-topbar-text-muted)', display: 'inline-flex', alignItems: 'center', gap: 6 }}>
          <Clock size={14} /> Shift {till.shift.shiftNo} · since {dayjs(till.shift.openedAt).format('h:mm A')}
        </span>
      )}
      {till.shift && <ShiftPulse shiftId={till.shift.id} branchId={branchId} />}
      <div style={{ flex: 1 }} />
      <Tooltip title={sound ? 'Till sounds are on' : 'Till sounds are off'}>
        <Button type="text" aria-label={sound ? 'Turn till sounds off' : 'Turn till sounds on'} aria-pressed={sound}
          icon={sound ? <Volume2 size={18} /> : <VolumeX size={18} />}
          onClick={() => { setSoundOn(!sound); setSound(!sound); if (!sound) setTimeout(beep, 0); }} />
      </Tooltip>
      <Tooltip title="Open the screen that faces the customer; drag it onto the second monitor">
        <Button icon={<MonitorSmartphone size={16} />} onClick={openCustomerScreen}>Customer screen</Button>
      </Tooltip>
      <Link to="/sales/invoices"><Button icon={<ReceiptText size={16} />}>Bills</Button></Link>
      {till.shift && <TillReturnButton />}
      {till.shift && canReceive && <TakePaymentButton till={till} />}
      {till.shift && <Button onClick={onShift}>Shift &amp; cash</Button>}
      <Flex align="center" gap={8}>
        <Avatar size={32} style={{ background: token.colorPrimaryBg, color: token.colorPrimary, fontWeight: 600 }}>{initialsFrom(userName || '?')}</Avatar>
        <span style={{ display: 'flex', flexDirection: 'column', lineHeight: 1.2 }}>
          <span style={{ fontSize: 13, fontWeight: 500 }}>{userName}</span>
          <span style={{ fontSize: 11, color: 'var(--app-topbar-text-muted)' }}>{role}</span>
        </span>
      </Flex>
    </header>
  );
}

// ------------------------------------------------------------------ register

function Register({ till, offline }: { till: Till; offline: OfflineQueue }) {
  const { token } = useToken();
  const { message } = App.useApp();
  const qc = useQueryClient();
  const canAddCustomer = useCan('party.customers.write');
  const [lines, setLines] = useState<CartLine[]>([]);
  const [billDisc, setBillDisc] = useState<Discount>({});
  const [customer, setCustomer] = useState<Customer | null>(null);
  const [salesmanId, setSalesmanId] = useState<number | undefined>();
  const [mode, setMode] = useState<'single' | 'split'>('single');
  const [method, setMethod] = useState(till.paymentMethods[0]?.code ?? 'CASH');
  const [received, setReceived] = useState<number | null>(null);
  const [reference, setReference] = useState('');
  const [split, setSplit] = useState<PayRow[]>([]);
  const [idemKey, setIdemKey] = useState(newKey);
  const [busy, setBusy] = useState(false);
  const [approval, setApproval] = useState<string | null>(null);
  const [reservedApproval, setReservedApproval] = useState<string | null>(null);
  const discountToken = useRef<string | undefined>(undefined);
  const [redeem, setRedeem] = useState<number | null>(null);
  const [done, setDone] = useState<Invoice | null>(null);
  const [error, setError] = useState<string | null>(null);
  const scanRef = useRef<{ focus: () => void } | null>(null);
  const { user } = useAuth();
  const userId = user?.id ?? 0;
  const [held, setHeld] = useState<HeldBill<HeldCart>[]>(() => loadHeld<HeldCart>(userId));
  const [note, setNote] = useState<{ no: string; balance: number } | null>(null);

  // ---- totals (same rules as the server)
  useCatalogCopy(user?.branch?.id);

  const gross = round2(lines.reduce((s, l) => s + l.item.price * l.qty, 0));
  const lineDisc = round2(lines.reduce((s, l) => s + lineDiscount(l), 0));
  const afterLines = round2(gross - lineDisc);
  const billDiscount = billDisc.amount ? Math.min(round2(billDisc.amount), afterLines)
    : billDisc.percent ? Math.min(round2((afterLines * billDisc.percent) / 100), afterLines) : 0;
  const loyaltyOn = till.loyalty.enabled && !!customer;
  const points = useQuery({ queryKey: ['loyalty', customer?.id], queryFn: () => salesApi.loyalty(customer!.id), enabled: loyaltyOn });
  const pointsBalance = points.data?.balance ?? 0;
  const pointsValue = loyaltyOn ? round2((redeem ?? 0) * till.loyalty.pointValue) : 0;
  const maxRedeem = Math.max(0, Math.min(pointsBalance, Math.floor((afterLines - billDiscount) / till.loyalty.pointValue)));
  const discount = round2(lineDisc + billDiscount + pointsValue);
  const exact = round2(gross - discount);
  const total = roundTo(exact, till.roundTo);
  const roundOff = round2(total - exact);
  const pieces = lines.reduce((s, l) => s + l.qty, 0);
  // Points are the customer's own; only shop discounts count against the cashier's limit.
  const discountPct = gross > 0 ? ((discount - pointsValue) * 100) / gross : 0;
  const overLimit = discountPct > till.maxDiscountPercent + 1e-9;

  const methodOf = (code: string) => till.paymentMethods.find((m) => m.code === code);
  const kind = methodOf(method)?.kind ?? 'CASH';
  const payments = useMemo(() => {
    if (mode === 'split') {
      return split.filter((r) => (r.amount ?? 0) > 0).map((r) => ({ methodCode: r.code, amount: r.amount!, reference: r.reference || undefined }));
    }
    if (total <= 0) return [];
    if (kind === 'CASH') return [{ methodCode: method, amount: received ?? total }];
    return [{ methodCode: method, amount: total, reference: reference || undefined }];
  }, [mode, split, total, kind, method, received, reference]);
  const tendered = round2(payments.reduce((s, p) => s + p.amount, 0));
  const nonCash = round2(payments.filter((p) => methodOf(p.methodCode)?.kind !== 'CASH').reduce((s, p) => s + p.amount, 0));
  const change = round2(Math.max(0, tendered - total));
  const due = round2(Math.max(0, total - tendered));
  const needsCustomer = payments.some((p) => methodOf(p.methodCode)?.kind === 'CREDIT') && !customer;
  const redeemProblem = !loyaltyOn || !redeem ? null
    : redeem < till.loyalty.minRedeem ? `Use at least ${till.loyalty.minRedeem} points`
    : redeem > pointsBalance ? `Only ${pointsBalance} points` : redeem > maxRedeem ? 'Too many points for this bill' : null;
  const payProblem = lines.length === 0 ? 'Scan an item to start'
    : redeemProblem ? redeemProblem
    : due > 0 ? `Rs ${amount(due, false)} still due`
    : nonCash > total ? 'Only cash can give change'
    : needsCustomer ? 'Pick the customer for a sale on account' : null;

  useDisplayFeed({
    cashier: user?.fullName?.split(' ')[0] ?? '',
    customer: customer?.name ?? null,
    points: loyaltyOn && points.data ? pointsBalance : null,
    lines: lines.map((l) => ({ name: l.item.productName, variant: optionsLabel(l.item), qty: l.qty, gross: l.item.price * l.qty, net: l.item.price * l.qty - lineDiscount(l) })),
    gross, discount, total, pieces,
    done: done ? {
      invoiceNo: done.invoiceNo, total: done.total, change: done.changeDue, customer: done.customerName,
      earned: done.loyalty?.earned ?? 0, balance: done.loyalty?.balance ?? null,
    } : null,
  });
  const paidView = !!done && lines.length === 0;

  const [flash, setFlash] = useState<{ id: number; at: number } | null>(null);
  const [picking, setPicking] = useState<{ id: number; name: string; category?: string | null; current?: number } | null>(null);
  const customerRef = useRef<{ focus: () => void } | null>(null);

  const add = useCallback((item: VariantLookup) => {
    setDone(null);
    setError(null);
    setFlash({ id: item.variantId, at: Date.now() });
    beep();
    setLines((ls) => {
      const i = ls.findIndex((l) => l.item.variantId === item.variantId && !l.discAmount && !l.discPercent);
      if (i >= 0) return ls.map((l, j) => (j === i ? { ...l, qty: l.qty + 1 } : l));
      return [...ls, { key: newKey(), item, qty: 1 }];
    });
  }, []);

  const reset = useCallback(() => {
    setLines([]); setBillDisc({}); setCustomer(null); setSalesmanId(undefined); setMode('single'); setRedeem(null);
    discountToken.current = undefined;
    setMethod(till.paymentMethods[0]?.code ?? 'CASH'); setReceived(null); setReference(''); setSplit([]);
    setIdemKey(newKey()); setError(null);
    setTimeout(() => scanRef.current?.focus(), 0);
  }, [till.paymentMethods]);

  // pay() reaches the latest keepOffline (defined below) through this ref.
  const keepOfflineRef = useRef<() => void>(() => {});
  useEffect(() => { keepOfflineRef.current = keepOffline; });

  const pay = useCallback(async (tokens?: { discount?: string; reserved?: string }) => {
    if (payProblem || busy) return;
    if (tokens?.discount) discountToken.current = tokens.discount;
    const overrideToken = discountToken.current;
    if (overLimit && !till.canOverrideDiscount && !overrideToken) {
      setApproval(`The discount is ${discountPct.toFixed(1)}%, above your limit of ${till.maxDiscountPercent}%.`);
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const inv = await salesApi.checkout({
        idempotencyKey: idemKey,
        customerId: customer?.id,
        salesmanId,
        lines: lines.map((l) => ({ variantId: l.item.variantId, qty: l.qty, discountAmount: l.discAmount, discountPercent: l.discPercent })),
        billDiscountAmount: billDisc.amount,
        billDiscountPercent: billDisc.percent,
        payments,
        overrideToken,
        redeemPoints: loyaltyOn && redeem ? redeem : undefined,
        reservedOverrideToken: tokens?.reserved,
      });
      setDone(inv);
      chime();
      reset();
      void qc.invalidateQueries({ queryKey: ['shift-summary'] });
      void qc.invalidateQueries({ queryKey: ['stock'] });
      setTimeout(printReceipt, 50);
    } catch (e) {
      if (isOffline(e)) {
        offline.markOffline();
        keepOfflineRef.current();
        return;
      }
      if (e instanceof ApiError && e.code === 'DISCOUNT_NEEDS_APPROVAL') setApproval(e.message);
      else if (e instanceof ApiError && e.code === 'ONLINE_RESERVED') setReservedApproval(e.message);
      else setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  }, [payProblem, busy, overLimit, till, discountPct, idemKey, customer, salesmanId, lines, billDisc, payments, reset, qc,
    loyaltyOn, redeem, offline]);

  /**
   * The server can't be reached: keep a cash, card or wallet sale here to send later
   * and print its receipt with an offline number. Anything that needs the server to
   * decide (credit note, on account, points, a manager's approval) waits.
   */
  function keepOffline() {
    const kinds = payments.map((p) => till.paymentMethods.find((m) => m.code === p.methodCode)?.kind);
    if (kinds.some((k) => k === 'STORE_CREDIT' || k === 'CREDIT') || (loyaltyOn && redeem) || overLimit) {
      setError("Can't reach the server. Offline, a sale can be paid only in cash, card or wallet, without points or a manager's approval.");
      return;
    }
    const ref = nextOfflineRef(userId);
    const at = dayjs();
    const request = {
      idempotencyKey: idemKey, customerId: customer?.id, salesmanId,
      lines: lines.map((l) => ({ variantId: l.item.variantId, qty: l.qty, discountAmount: l.discAmount, discountPercent: l.discPercent })),
      billDiscountAmount: billDisc.amount, billDiscountPercent: billDisc.percent, payments,
      offlineAt: at.format('YYYY-MM-DDTHH:mm:ss'), offlineRef: ref,
    };
    // The receipt is worked out here; the server books the same numbers when it is back.
    const shareBase = afterLines;
    const billOff = round2(discount - lineDisc);
    let billLeft = billOff;
    const receipt: Invoice = {
      id: 0, invoiceNo: ref, branchId: user?.branch?.id ?? 0, branchName: till.branchName, shiftId: till.shift?.id ?? 0,
      invoiceDate: at.format('YYYY-MM-DD'), soldAt: at.format('YYYY-MM-DDTHH:mm:ss'), cashier: user?.username ?? '',
      customerId: customer?.id ?? null, customerName: customer?.name ?? null, customerPhone: customer?.phone ?? null,
      salesmanId: salesmanId ?? null, salesmanName: till.salesmen.find((m) => m.id === salesmanId)?.name ?? null, status: 'POSTED',
      gross, discount, roundOff, total, tendered, changeDue: change, discountApprovedBy: null,
      notes: 'Offline sale: the bill number is given when the till reconnects.', journalEntryId: null,
      lines: lines.map((l, i) => {
        const own = lineDiscount(l);
        const net = l.item.price * l.qty - own;
        const share = i === lines.length - 1 ? billLeft : round2(shareBase ? (billOff * net) / shareBase : 0);
        billLeft = round2(billLeft - share);
        return { id: i, lineNo: i + 1, variantId: l.item.variantId, sku: l.item.sku, barcode: l.item.barcode,
          label: `${l.item.productName}${optionsLabel(l.item) ? ` ${optionsLabel(l.item)}` : ''}`, qty: l.qty,
          unitPrice: l.item.price, discount: round2(own + share), lineTotal: round2(net - share), returnedQty: 0 };
      }),
      payments: payments.map((p) => {
        const m = till.paymentMethods.find((x) => x.code === p.methodCode);
        return { methodCode: p.methodCode, methodName: m?.name ?? p.methodCode, kind: m?.kind ?? 'CASH', amount: p.amount, reference: ('reference' in p ? p.reference : undefined) ?? null };
      }),
      shop: till.shop, voidedAt: null, voidedBy: null, voidReason: null, returns: [], shiftOpen: true, loyalty: null,
    };
    try {
      keepSale(userId, { ref, request, receipt });
    } catch {
      setError('This browser could not keep the sale. Write it down and enter it when the server is back.');
      return;
    }
    setDone(receipt);
    reset();
    message.warning(`Server not reachable: sale kept as ${ref}; it will be sent automatically.`);
    setTimeout(printReceipt, 50);
  }

  const hold = useCallback(() => {
    if (!lines.length) return;
    const label = `${customer?.name ?? 'Walk-in'} · ${lines.length} item${lines.length === 1 ? '' : 's'} · ${dayjs().format('h:mm A')}`;
    const next = [...held, { id: newKey(), heldAt: new Date().toISOString(), label, total, cart: { lines, billDisc, customer, salesmanId } }];
    setHeld(next);
    saveHeld(userId, next);
    message.info('Bill held. Recall it from "Held".');
    reset();
  }, [lines, customer, held, total, billDisc, salesmanId, userId, message, reset]);

  const recall = (h: HeldBill<HeldCart>) => {
    if (lines.length) {
      message.warning('Hold or clear the bill on screen first.');
      return;
    }
    setLines(h.cart.lines);
    setBillDisc(h.cart.billDisc);
    setCustomer(h.cart.customer);
    setSalesmanId(h.cart.salesmanId);
    const next = held.filter((x) => x.id !== h.id);
    setHeld(next);
    saveHeld(userId, next);
  };

  const checkNote = async () => {
    try {
      const n = await salesApi.creditNote(reference);
      setNote({ no: n.noteNo, balance: n.balance });
      if (n.balance <= 0) message.warning(`Credit note ${n.noteNo} is already used up.`);
    } catch (e) {
      setNote(null);
      message.error(errorMessage(e));
    }
  };

  // ---- keyboard: F2 scan, F4 hold, F8 pay, Esc clear
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'F2') { e.preventDefault(); scanRef.current?.focus(); }
      if (e.key === 'F6') { e.preventDefault(); customerRef.current?.focus(); }
      if (e.key === 'F8') { e.preventDefault(); void pay(); }
      if (e.key === 'F4') { e.preventDefault(); hold(); }
      if (e.key === 'Escape' && lines.length && !document.querySelector('.ant-modal-wrap, .ant-drawer-open')) {
        e.preventDefault();
        reset();
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [pay, reset, hold, lines.length]);

  const card = { background: token.colorBgContainer, border: `1px solid ${token.colorBorderSecondary}`, borderRadius: 12 } as const;

  return (
    <main className="till-main">
      {/* ---------------- left: scan + cart */}
      <section style={{ minWidth: 0, minHeight: 0, display: 'flex', flexDirection: 'column', gap: 12 }}>
        <ScanBox onPick={add} inputRef={scanRef}
          onProduct={(v) => setPicking({ id: v.productId, name: v.productName })} />
        <VariantPicker product={picking} onClose={() => { setPicking(null); scanRef.current?.focus(); }}
          onPick={(v) => { add(v); setPicking(null); setTimeout(() => scanRef.current?.focus(), 0); }} />
        <div style={{ ...card, flex: 1, display: 'flex', flexDirection: 'column', overflow: 'hidden', minHeight: 320 }}>
          {lines.length > 0 && <CartHeader />}
          <div style={{ flex: 1, overflowY: 'auto' }}>
            {lines.length === 0 ? (
              <EmptyBill onPick={(q: QuickItem) => (q.variants > 1
                ? setPicking({ id: q.item.productId, name: q.item.productName, category: q.category, current: q.item.variantId })
                : add(q.item))} />
            ) : lines.map((l, i) => (
              <CartRow key={l.key} n={i + 1} line={l}
                flashAt={flash && flash.id === l.item.variantId && !l.discAmount && !l.discPercent ? flash.at : undefined}
                onSizes={() => setPicking({ id: l.item.productId, name: l.item.productName, current: l.item.variantId })}
                onQty={(q) => setLines((ls) => ls.map((x) => (x.key === l.key ? { ...x, qty: q } : x)))}
                onDiscount={(d) => setLines((ls) => ls.map((x) => (x.key === l.key ? { ...x, discAmount: d.amount, discPercent: d.percent } : x)))}
                onRemove={() => setLines((ls) => ls.filter((x) => x.key !== l.key))} />
            ))}
          </div>
          <Flex wrap gap={8} align="center" style={{ padding: '10px 16px', borderTop: `1px solid ${token.colorBorderSecondary}` }}>
            <HoldButtons held={held} canHold={lines.length > 0} onHold={hold} onRecall={recall} />
            <DiscountButton label="Bill discount" value={billDisc} onChange={setBillDisc} max={afterLines} disabled={!lines.length} />
            <div style={{ flex: 1 }} />
            {lines.length > 0 && (
              <span style={{ alignSelf: 'center', fontSize: 13, color: token.colorTextSecondary }}>
                {lines.length} item{lines.length === 1 ? '' : 's'}, {pieces} piece{pieces === 1 ? '' : 's'}
              </span>
            )}
            <Button type="text" danger disabled={!lines.length} onClick={reset}>Clear bill <KbdHint keys="Esc" style={{ marginLeft: 6 }} /></Button>
          </Flex>
        </div>
      </section>

      {/* ---------------- right: customer, totals, payment */}
      <aside className="till-side" style={{ ...card, background: token.colorBgElevated }}>
        <div className="till-side-scroll">
        <div style={{ padding: '14px 16px', display: 'grid', gridTemplateColumns: '3fr 2fr', gap: 10, borderBottom: `1px solid ${token.colorBorderSecondary}` }}>
          <div>
            <span className="till-label"><UserRound size={13} /> Customer</span>
            <CustomerPicker selectRef={customerRef} value={customer} onChange={(c) => { setCustomer(c); setRedeem(null); }} canAdd={canAddCustomer} />
          </div>
          <div>
            <span className="till-label"><Star size={13} /> Salesman</span>
            <Select allowClear value={salesmanId} onChange={setSalesmanId} placeholder="None" style={{ width: '100%' }}
              options={till.salesmen.map((s) => ({ value: s.id, label: s.name }))} />
          </div>
          {loyaltyOn && (
            <Flex align="center" gap={8} wrap style={{ gridColumn: '1 / -1' }}>
              <Star size={16} color={token.colorWarning} />
              <Typography.Text>{points.isLoading ? '…' : <><strong>{pointsBalance}</strong> points
                <Typography.Text type="secondary"> (Rs {amount(pointsBalance * till.loyalty.pointValue, false)})</Typography.Text></>}</Typography.Text>
              <div style={{ flex: 1 }} />
              {pointsBalance >= till.loyalty.minRedeem && maxRedeem >= till.loyalty.minRedeem && (
                <>
                  <InputNumber size="small" min={0} max={maxRedeem} precision={0} placeholder="Use points" value={redeem}
                    onChange={setRedeem} style={{ width: 110 }} />
                  <Button size="small" onClick={() => setRedeem(maxRedeem)}>Use all</Button>
                </>
              )}
            </Flex>
          )}
        </div>

        <TotalDisplay total={total} pieces={pieces} rows={[
          { label: 'Items at full price', value: rupees(gross) },
          ...(discount - pointsValue > 0 ? [{ label: overLimit ? 'Discount (needs approval)' : 'Discount', value: `−${rupees(round2(discount - pointsValue))}`, good: true }] : []),
          ...(pointsValue > 0 ? [{ label: `Points used (${redeem})`, value: `−${rupees(pointsValue)}`, good: true }] : []),
          ...(roundOff !== 0 ? [{ label: 'Rounding', value: `${roundOff > 0 ? '+' : '−'}${rupees(Math.abs(roundOff))}` }] : []),
        ]} />

        {paidView && done ? (
          <PaidCard invoice={done} actions={<>
            <Flex gap={8}>
              <Button size="large" icon={<Printer size={16} />} onClick={() => printReceipt()} style={{ flex: 1 }}>Reprint</Button>
              <div style={{ flex: 1, display: 'grid' }}><WhatsAppButton invoice={done} icon={<MessageCircle size={16} />} /></div>
            </Flex>
          </>} />
        ) : (
        <div style={{ padding: '14px 16px 16px', display: 'flex', flexDirection: 'column', gap: 12 }}>
          <Flex justify="space-between" align="center">
            <span className="till-label" style={{ fontSize: 13 }}><CreditCard size={14} /> Payment</span>
            <Segmented size="small" value={mode} onChange={(v) => {
              setMode(v as 'single' | 'split');
              if (v === 'split' && split.length === 0) setSplit([{ code: till.paymentMethods[0]?.code ?? 'CASH', amount: total || null }]);
            }} options={[{ label: 'One way', value: 'single' }, { label: 'Split', value: 'split' }]} />
          </Flex>

          {mode === 'single' ? (
            <>
              <MethodPicker methods={till.paymentMethods} value={method}
                onChange={(code) => { setMethod(code); setReceived(null); setReference(''); setNote(null); }} />
              {kind === 'CASH' ? (
                <>
                  <InputNumber size="large" min={0} max={99_999_999} precision={0} prefix="Rs" placeholder={`Cash received (${amount(total, false)})`}
                    value={received} onChange={setReceived} style={{ width: '100%' }} onPressEnter={() => void pay()} />
                  {total > 0 && (
                    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, minmax(0, 1fr))', gap: 6 }}>
                      {quickCash(total).map((v) => (
                        <Button key={v} onClick={() => setReceived(v)} type={received === v ? 'primary' : 'default'} ghost={received === v}
                          icon={v === total ? <HandCoins size={14} /> : <Banknote size={14} />}
                          style={{ fontVariantNumeric: 'tabular-nums', paddingInline: 6 }}>{v === total ? 'Exact' : shortAmount(v)}</Button>
                      ))}
                    </div>
                  )}
                  <Flex justify="space-between" align="center" style={{ padding: '10px 12px', borderRadius: 8,
                    border: `1px dashed ${change > 0 ? token.colorSuccessBorder : token.colorBorder}`,
                    background: change > 0 ? token.colorSuccessBg : 'transparent' }}>
                    <Flex align="center" gap={8} style={{ fontSize: 13, color: change > 0 ? token.colorSuccessText : token.colorTextSecondary }}>
                      <HandCoins size={16} /> Change to give back
                    </Flex>
                    <strong className="money" style={{ fontSize: 20, color: change > 0 ? token.colorSuccessText : token.colorTextQuaternary }}>{rupees(change)}</strong>
                  </Flex>
                </>
              ) : kind === 'STORE_CREDIT' ? (
                <Flex vertical gap={8}>
                  <Input.Search size="large" placeholder="Credit note number (scan the slip)" enterButton="Check" maxLength={60}
                    value={reference} onChange={(e) => { setReference(e.target.value); setNote(null); }} onSearch={() => void checkNote()} />
                  {note && note.balance < total && (
                    <Alert type="info" showIcon title={`${note.no} covers ${rupees(note.balance)} of ${rupees(total)}.`}
                      action={<Button size="small" onClick={() => {
                        setMode('split');
                        setSplit([{ code: method, amount: note.balance, reference: note.no }, { code: 'CASH', amount: round2(total - note.balance) }]);
                      }}>Pay the rest</Button>} />
                  )}
                  {note && note.balance >= total && <Typography.Text type="success">{note.no} has {rupees(note.balance)}; it covers this bill.</Typography.Text>}
                </Flex>
              ) : kind !== 'CREDIT' ? (
                <Input size="large" placeholder="Reference (last 4 digits / transaction ID)" maxLength={60}
                  value={reference} onChange={(e) => setReference(e.target.value)} />
              ) : (
                <Typography.Text type="secondary">The full amount goes on the customer's account.</Typography.Text>
              )}
            </>
          ) : (
            <SplitRows till={till} rows={split} onChange={setSplit} due={due} />
          )}

          {error && <Alert type="error" showIcon title={error} closable onClose={() => setError(null)} />}
        </div>
        )}
        </div>
        <div style={{ padding: 12, borderTop: `1px solid ${token.colorBorderSecondary}`, flexShrink: 0 }}>
          {paidView ? (
            <Button size="large" block onClick={() => { setDone(null); setTimeout(() => scanRef.current?.focus(), 0); }}
              style={{ height: 54, fontSize: 17, fontWeight: 700, borderRadius: 10, background: token.colorTextHeading, color: token.colorBgElevated, border: 0 }}>
              Start the next bill
            </Button>
          ) : (
          <Button type="primary" size="large" block disabled={!!payProblem} loading={busy} onClick={() => void pay()}
            style={{ height: 54, fontSize: 17, fontWeight: 600, borderRadius: 10, boxShadow: payProblem ? undefined : '0 8px 20px rgba(0,0,0,0.12)' }}>
            {payProblem ?? <>Pay {rupees(total)} <span style={{ opacity: 0.65, fontSize: 12, marginLeft: 8, fontWeight: 500 }}>F8</span></>}
          </Button>
          )}
        </div>
      </aside>

      <ManagerApproval open={!!approval} reason={approval ?? ''} permission="sales.discounts.override" action="sale.discount"
        onCancel={() => setApproval(null)}
        onApproved={(t, name) => { setApproval(null); message.success(`Approved by ${name}`); void pay({ discount: t }); }} />
      <ManagerApproval open={!!reservedApproval} reason={reservedApproval ?? ''} permission="online.orders.write" action="sale.online-reserved"
        onCancel={() => setReservedApproval(null)}
        onApproved={(t, name) => { setReservedApproval(null); message.success(`Approved by ${name}`); void pay({ reserved: t }); }} />
      {done && <Receipt invoice={done} />}
    </main>
  );
}

/** Exact, then the notes a customer usually hands over (next 500, 1000, 5000 above the total). */
function quickCash(total: number): number[] {
  if (total <= 0) return [];
  const out = new Set<number>([total]);
  for (const step of [500, 1000, 5000]) {
    const up = Math.ceil(total / step) * step;
    out.add(up > total ? up : up + step);
  }
  return [...out].sort((a, b) => a - b).slice(0, 4);
}

// ------------------------------------------------------------------ pieces

function ScanBox({ onPick, onProduct, inputRef }: {
  onPick: (v: VariantLookup) => void; onProduct: (v: VariantLookup) => void; inputRef: RefObject<{ focus: () => void } | null>;
}) {
  const { token } = useToken();
  const { message } = App.useApp();
  const { user } = useAuth();
  const [text, setText] = useState('');
  const term = useDebounced(text, 200);
  const found = useQuery({
    queryKey: ['variant-search', term],
    queryFn: () => http.get<VariantLookup[]>(`/catalog/variants?q=${encodeURIComponent(term)}&limit=12`),
    enabled: term.trim().length >= 2 && !/^\d{8,}$/.test(term.trim()),
  });
  const scan = async () => {
    const code = text.trim();
    if (!code) return;
    try {
      onPick(await http.get<VariantLookup>(`/catalog/variants/lookup?code=${encodeURIComponent(code)}`));
      setText('');
    } catch (e) {
      const copy = isOffline(e) && user?.branch ? lookupOffline(user.branch.id, code) : null;
      if (copy) {
        onPick(copy);
        setText('');
      } else if (isOffline(e)) {
        message.error('Offline, and this code is not in the till\'s saved catalog.');
      } else {
        message.error(errorMessage(e));
      }
    }
  };
  // A product found in several sizes or colours shows once and opens the picker; a single match adds straight away.
  const groups = new Map<number, VariantLookup[]>();
  for (const v of found.data ?? []) groups.set(v.productId, [...(groups.get(v.productId) ?? []), v]);
  const options = [...groups.values()].map((vs) => {
    const v = vs[0];
    const many = vs.length > 1;
    const prices = vs.map((x) => x.price);
    const lo = Math.min(...prices);
    const hi = Math.max(...prices);
    return {
      value: many ? `p:${v.productId}` : String(v.variantId),
      label: (
        <Flex justify="space-between" align="center" gap={12}>
          <Flex align="center" gap={10} style={{ minWidth: 0 }}>
            <span style={{ width: 28, height: 28, borderRadius: 8, flexShrink: 0, display: 'grid', placeItems: 'center',
              color: many ? token.colorInfo : token.colorPrimary,
              background: `color-mix(in srgb, ${many ? token.colorInfo : token.colorPrimary} 12%, transparent)` }}>
              {many ? <Layers size={15} /> : <Barcode size={15} />}
            </span>
            <span style={{ display: 'flex', flexDirection: 'column', lineHeight: 1.25, minWidth: 0 }}>
              <span style={{ fontWeight: 600, overflow: 'hidden', textOverflow: 'ellipsis' }}>{v.productName}</span>
              <span style={{ fontSize: 12, color: token.colorTextTertiary }}>
                {many ? `${vs.length} sizes / colours · pick one` : `${optionsLabel(v)} · ${v.sku}`}
              </span>
            </span>
          </Flex>
          <span className="money" style={{ fontWeight: 600 }}>{lo === hi ? rupees(lo) : `${rupees(lo)}–${shortAmount(hi)}`}</span>
        </Flex>
      ),
    };
  });
  return (
    <div className="till-scan" style={{
      display: 'flex', alignItems: 'center', gap: 12, height: 54, padding: '0 14px 0 10px', borderRadius: 12, flexShrink: 0,
      background: token.colorBgElevated, border: `1px solid ${token.colorBorder}`,
    }}>
      <span style={{ width: 32, height: 32, borderRadius: 8, display: 'grid', placeItems: 'center', color: token.colorPrimary,
        background: `color-mix(in srgb, ${token.colorPrimary} 10%, transparent)` }}><Barcode size={18} /></span>
      <AutoComplete
        ref={inputRef as never}
        autoFocus value={text} onChange={setText} variant="borderless" style={{ flex: 1, fontSize: 16 }}
        placeholder="Scan barcode or search by name, article, SKU…"
        options={options}
        onSelect={(id: string) => {
          if (id.startsWith('p:')) {
            const v = found.data?.find((x) => String(x.productId) === id.slice(2));
            if (v) { onProduct(v); setText(''); }
            return;
          }
          const v = found.data?.find((x) => String(x.variantId) === id);
          if (v) { onPick(v); setText(''); }
        }}
        onInputKeyDown={(e) => {
          if (e.key === 'Enter' && (/^\d{8,}$/.test(text.trim()) || !(found.data ?? []).length)) { e.preventDefault(); void scan(); }
        }} />
      <KbdHint keys="F2" />
    </div>
  );
}

const COLS = '28px minmax(0, 1fr) 128px 96px 110px 72px';

function CartHeader() {
  const { token } = useToken();
  return (
    <div style={{
      display: 'grid', gridTemplateColumns: COLS, gap: 12, padding: '10px 20px', fontSize: 12, fontWeight: 600,
      color: token.colorTextTertiary, borderBottom: `1px solid ${token.colorBorderSecondary}`, background: token.colorFillQuaternary,
    }}>
      <span>#</span><span>Item</span><span>Qty</span><span style={{ textAlign: 'right' }}>Price</span><span style={{ textAlign: 'right' }}>Total</span><span />
    </div>
  );
}

function CartRow({ n, line, flashAt, onQty, onDiscount, onRemove, onSizes }: {
  n: number; line: CartLine; flashAt?: number; onQty: (q: number) => void; onDiscount: (d: Discount) => void;
  onRemove: () => void; onSizes: () => void;
}) {
  const { token } = useToken();
  const rowRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (flashAt) rowRef.current?.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
  }, [flashAt]);
  const gross = line.item.price * line.qty;
  const d = lineDiscount(line);
  const pct = d > 0 ? Math.round((d / gross) * 100) : 0;
  return (
    <div ref={rowRef} className="till-row" style={{ display: 'grid', gridTemplateColumns: COLS, gap: 12, alignItems: 'center', padding: '12px 20px',
      borderBottom: `1px solid ${token.colorBorderSecondary}`, position: 'relative' }}>
      {flashAt && <span key={flashAt} aria-hidden className="till-flash" />}
      <span style={{ width: 24, height: 24, borderRadius: 999, display: 'grid', placeItems: 'center', fontSize: 12, fontWeight: 600,
        color: token.colorPrimary, background: `color-mix(in srgb, ${token.colorPrimary} 10%, transparent)`, fontVariantNumeric: 'tabular-nums' }}>{n}</span>
      <div style={{ minWidth: 0 }}>
        <Flex align="center" gap={8} style={{ minWidth: 0 }}>
          <span style={{ fontSize: 15, fontWeight: 600, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{line.item.productName}</span>
          {pct > 0 && (
            <span style={{ flexShrink: 0, fontSize: 11, fontWeight: 700, padding: '1px 7px', borderRadius: 999,
              color: token.colorSuccessText, background: token.colorSuccessBg, border: `1px solid ${token.colorSuccessBorder}` }}>
              −{line.discPercent ?? pct}%
            </span>
          )}
        </Flex>
        <Flex align="center" gap={6} style={{ fontSize: 13, color: token.colorTextSecondary }}>
          <Tooltip title="Change size or colour">
            <button type="button" className="till-press till-variant" onClick={onSizes}
              style={{ all: 'unset', cursor: 'pointer', display: 'inline-flex', alignItems: 'center', gap: 4, padding: '0 6px', borderRadius: 6,
                border: `1px dashed ${token.colorBorder}` }}>
              <Layers size={12} /> {optionsLabel(line.item)}
            </button>
          </Tooltip>
          <span style={{ color: token.colorTextTertiary }}>{line.item.sku}</span>
        </Flex>
      </div>
      <Flex align="center" style={{ border: `1px solid ${token.colorBorder}`, borderRadius: 999, width: 'fit-content', padding: 2, background: token.colorBgElevated }}>
        <Button type="text" shape="circle" size="small" aria-label="Less" icon={<Minus size={14} />} disabled={line.qty <= 1} onClick={() => onQty(line.qty - 1)} />
        <span style={{ width: 30, textAlign: 'center', fontWeight: 700, fontVariantNumeric: 'tabular-nums' }}>{line.qty}</span>
        <Button type="text" shape="circle" size="small" aria-label="More" icon={<Plus size={14} />} onClick={() => onQty(line.qty + 1)} />
      </Flex>
      <span className="money" style={{ textAlign: 'right', color: token.colorTextSecondary }}>{amount(line.item.price, false)}</span>
      <span className="money" style={{ textAlign: 'right', display: 'flex', flexDirection: 'column', lineHeight: 1.2 }}>
        {d > 0 && <span style={{ fontSize: 12, color: token.colorTextTertiary, textDecoration: 'line-through' }}>{amount(gross, false)}</span>}
        <span style={{ fontWeight: 700, fontSize: 15, color: d > 0 ? token.colorSuccessText : undefined }}>{amount(gross - d, false)}</span>
      </span>
      <Flex gap={2} justify="flex-end">
        <DiscountButton icon value={{ amount: line.discAmount, percent: line.discPercent }} onChange={onDiscount} max={gross} />
        <Tooltip title="Remove"><Button type="text" danger aria-label="Remove" icon={<Trash2 size={16} />} onClick={onRemove} /></Tooltip>
      </Flex>
    </div>
  );
}

function DiscountButton({ label, icon, value, onChange, max, disabled }: {
  label?: string; icon?: boolean; value: Discount; onChange: (d: Discount) => void; max: number; disabled?: boolean;
}) {
  const [open, setOpen] = useState(false);
  const [by, setBy] = useState<'percent' | 'amount'>(value.amount ? 'amount' : 'percent');
  const [n, setN] = useState<number | null>(value.amount ?? value.percent ?? null);
  const active = !!(value.amount || value.percent);
  const apply = () => {
    onChange(!n ? {} : by === 'percent' ? { percent: Math.min(n, 100) } : { amount: Math.min(n, max) });
    setOpen(false);
  };
  return (
    <Popover open={open} onOpenChange={(o) => { setOpen(o); if (o) { setBy(value.amount ? 'amount' : 'percent'); setN(value.amount ?? value.percent ?? null); } }}
      trigger="click" placement="top" content={
        <Flex vertical gap={10} style={{ width: 240 }}>
          <Segmented block value={by} onChange={(v) => setBy(v as 'percent' | 'amount')} options={[{ label: '%', value: 'percent' }, { label: 'Rs', value: 'amount' }]} />
          <InputNumber autoFocus min={0} max={by === 'percent' ? 100 : max} precision={by === 'percent' ? 2 : 0} value={n} onChange={setN}
            prefix={by === 'amount' ? 'Rs' : undefined} suffix={by === 'percent' ? '%' : undefined} style={{ width: '100%' }} onPressEnter={apply} />
          <Flex gap={8} justify="flex-end">
            {active && <Button size="small" icon={<X size={14} />} onClick={() => { onChange({}); setOpen(false); }}>Remove</Button>}
            <Button size="small" type="primary" onClick={apply}>Apply</Button>
          </Flex>
        </Flex>
      }>
      {icon ? (
        <Tooltip title="Discount"><Button type={active ? 'primary' : 'text'} ghost={active} aria-label="Discount" icon={<Percent size={16} />} /></Tooltip>
      ) : (
        <Button disabled={disabled} icon={<Percent size={16} />} type={active ? 'primary' : 'default'} ghost={active}>
          {label}{active ? `: ${value.percent ? `${value.percent}%` : rupees(value.amount!)}` : ''}
        </Button>
      )}
    </Popover>
  );
}

function SplitRows({ till, rows, onChange, due }: { till: Till; rows: PayRow[]; onChange: (r: PayRow[]) => void; due: number }) {
  const set = (i: number, patch: Partial<PayRow>) => onChange(rows.map((r, j) => (j === i ? { ...r, ...patch } : r)));
  return (
    <Flex vertical gap={8}>
      {rows.map((r, i) => {
        const k = till.paymentMethods.find((m) => m.code === r.code)?.kind;
        return (
          <Flex key={i} gap={6} align="center">
            <Select value={r.code} style={{ width: 130 }} onChange={(code) => set(i, { code })}
              options={till.paymentMethods.map((m) => ({ value: m.code, label: m.name }))} />
            <InputNumber min={0} max={99_999_999} precision={0} prefix="Rs" value={r.amount} onChange={(v) => set(i, { amount: v })} style={{ flex: 1 }} />
            {k && k !== 'CASH' && k !== 'CREDIT' && (
              <Input placeholder={k === 'STORE_CREDIT' ? 'Note no' : 'Ref'} style={{ width: k === 'STORE_CREDIT' ? 130 : 80 }}
                value={r.reference} onChange={(e) => set(i, { reference: e.target.value })} />
            )}
            <Button type="text" aria-label="Remove" icon={<X size={14} />} onClick={() => onChange(rows.filter((_, j) => j !== i))} />
          </Flex>
        );
      })}
      <Button icon={<Plus size={14} />} onClick={() => onChange([...rows, { code: till.paymentMethods[0]?.code ?? 'CASH', amount: due || null }])}>
        Add payment{due > 0 ? ` (Rs ${amount(due, false)} due)` : ''}
      </Button>
    </Flex>
  );
}

function CustomerPicker({ value, onChange, canAdd, selectRef }: {
  value: Customer | null; onChange: (c: Customer | null) => void; canAdd: boolean; selectRef?: RefObject<{ focus: () => void } | null>;
}) {
  const { token } = useToken();
  const [q, setQ] = useState('');
  const term = useDebounced(q, 250);
  const [adding, setAdding] = useState<string | null>(null);
  const found = useQuery({
    queryKey: ['customers', 'till', term],
    queryFn: () => http.get<Page<Customer>>(`/customers?activeOnly=true&size=10&q=${encodeURIComponent(term)}`),
    enabled: term.trim().length >= 2,
  });
  const options = [
    ...(value && !found.data?.items.some((c) => c.id === value.id) ? [value] : []),
    ...(found.data?.items ?? []),
  ];
  const digits = term.replace(/[\s-]/g, '');
  const looksLikePhone = /^\+?\d{10,13}$/.test(digits);
  const empty = term.length >= 2 ? (found.isFetching ? <Spin size="small" /> : (
    <Flex vertical align="center" gap={8} style={{ padding: '8px 0' }}>
      <span>No customer {looksLikePhone ? 'with this number' : 'found'}</span>
      {canAdd && (
        <Button size="small" type="primary" ghost icon={<UserPlus size={14} />} onMouseDown={(e) => e.preventDefault()}
          onClick={() => setAdding(looksLikePhone ? digits : '')}>
          {looksLikePhone ? `Add ${digits}` : 'Add new customer'}
        </Button>
      )}
    </Flex>
  )) : (
    <Flex align="center" gap={6} style={{ color: token.colorTextTertiary }}><Phone size={13} /> Type a mobile number or name</Flex>
  );
  return (
    <>
      <Flex gap={4}>
        <Select ref={selectRef as never} showSearch allowClear filterOption={false} placeholder="Walk-in customer" style={{ flex: 1, minWidth: 0 }}
          popupMatchSelectWidth={320}
          value={value?.id} onSearch={setQ} onChange={(id) => onChange(options.find((c) => c.id === id) ?? null)}
          notFoundContent={empty}
          options={options.map((c) => ({
            value: c.id,
            label: (
              <Flex align="center" gap={8} style={{ minWidth: 0 }}>
                <span style={{ width: 20, height: 20, borderRadius: 999, flexShrink: 0, display: 'grid', placeItems: 'center', fontSize: 10, fontWeight: 700,
                  color: token.colorInfo, background: `color-mix(in srgb, ${token.colorInfo} 12%, transparent)` }}>{initialsFrom(c.name)}</span>
                <span style={{ overflow: 'hidden', textOverflow: 'ellipsis' }}>{c.name}</span>
                {c.phone && <span style={{ color: token.colorTextTertiary, fontSize: 12 }}>{c.phone}</span>}
              </Flex>
            ),
          }))} />
        {canAdd && <Tooltip title="New customer"><Button aria-label="New customer" icon={<UserPlus size={16} />} onClick={() => setAdding('')} /></Tooltip>}
      </Flex>
      <NewCustomer open={adding !== null} phone={adding ?? ''} onClose={() => setAdding(null)}
        onSaved={(c) => { setAdding(null); setQ(''); onChange(c); }} />
    </>
  );
}

function NewCustomer({ open, phone, onClose, onSaved }: { open: boolean; phone?: string; onClose: () => void; onSaved: (c: Customer) => void }) {
  const [form] = Form.useForm<{ name: string; phone: string }>();
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const save = async () => {
    const v = await form.validateFields();
    setBusy(true);
    try {
      const c = await http.post<Customer>('/customers', { ...v, creditLimit: 0 });
      form.resetFields();
      setError(null);
      onSaved(c);
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };
  return (
    <Modal open={open} title="New customer" okText="Save" onOk={() => void save()} confirmLoading={busy} onCancel={onClose} destroyOnHidden width={420}>
      {error && <Alert type="error" showIcon title={error} style={{ marginBottom: 12 }} />}
      <Form form={form} layout="vertical" requiredMark={false} initialValues={{ phone }}>
        <Form.Item name="phone" label="Mobile number" rules={[{ required: true, message: 'Enter the mobile number' }]}>
          <Input autoFocus={!phone} placeholder="0300 1234567" inputMode="tel" prefix={<Phone size={14} />} />
        </Form.Item>
        <Form.Item name="name" label="Name" rules={[{ required: true, message: 'Enter the name' }]}>
          <Input autoFocus={!!phone} maxLength={120} prefix={<UserRound size={14} />} />
        </Form.Item>
      </Form>
    </Modal>
  );
}
