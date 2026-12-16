import type { ReactNode } from 'react';
import { Flex, Skeleton, theme } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { Banknote, BookUser, CreditCard, Landmark, Smartphone, Ticket, type LucideIcon } from 'lucide-react';
import { http } from '@/lib/http';
import { shortAmount } from '@/lib/format';
import { KbdHint } from '@/components/KbdHint';
import { optionsLabel, type VariantLookup } from '@/pages/catalog/api';
import type { PaymentMethodRef } from './api';

type QuickItem = { item: VariantLookup; stock: number; sold: number };

/**
 * What fills the bill area while it is empty: the branch's best sellers as one-tap
 * tiles (most sales are a handful of items), and the keys that run the till.
 */
export function EmptyBill({ onPick, savedNote }: { onPick: (v: VariantLookup) => void; savedNote?: ReactNode }) {
  const { token } = theme.useToken();
  const quick = useQuery({
    queryKey: ['till-quick-items'],
    queryFn: () => http.get<QuickItem[]>('/sales/till/quick-items'),
    staleTime: 5 * 60_000,
    retry: false,
  });
  const items = quick.data ?? [];
  const anySold = items.some((q) => q.sold > 0);
  return (
    <div style={{ padding: '20px 20px 16px', display: 'flex', flexDirection: 'column', gap: 16, minHeight: '100%' }}>
      {savedNote}
      {(quick.isLoading || items.length > 0) && (
        <div>
          <Flex justify="space-between" align="baseline" style={{ marginBottom: 10 }}>
            <span style={{ fontSize: 15, fontWeight: 600, color: token.colorTextHeading }}>
              {anySold ? 'Selling most this month' : 'In stock'}
            </span>
            <span style={{ fontSize: 12, color: token.colorTextTertiary }}>Tap to add, or scan</span>
          </Flex>
          {quick.isLoading ? <Skeleton active paragraph={{ rows: 3 }} /> : (
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(168px, 1fr))', gap: 10 }}>
              {items.map((q) => <QuickTile key={q.item.variantId} q={q} onPick={onPick} />)}
            </div>
          )}
        </div>
      )}
      <div style={{ flex: 1 }} />
      <Flex wrap gap={18} justify="center" style={{ fontSize: 13, color: token.colorTextTertiary }}>
        <span><KbdHint keys="F2" /> Scan</span>
        <span><KbdHint keys="F4" /> Hold bill</span>
        <span><KbdHint keys="F8" /> Pay</span>
        <span><KbdHint keys="Esc" /> Clear</span>
      </Flex>
    </div>
  );
}

function QuickTile({ q, onPick }: { q: QuickItem; onPick: (v: VariantLookup) => void }) {
  const { token } = theme.useToken();
  const out = q.stock <= 0;
  const low = !out && q.stock <= 3;
  return (
    <button type="button" className="till-tile till-press" onClick={() => onPick(q.item)}
      style={{
        all: 'unset', boxSizing: 'border-box', cursor: 'pointer', display: 'flex', flexDirection: 'column', gap: 6,
        padding: '12px 12px 10px', borderRadius: 10, minHeight: 104,
        background: token.colorBgContainer, border: `1px solid ${token.colorBorderSecondary}`,
        borderLeft: `3px solid ${out ? token.colorError : low ? token.colorWarning : token.colorPrimary}`,
      }}>
      <span style={{ fontSize: 14, fontWeight: 600, lineHeight: 1.25, color: token.colorText,
        display: '-webkit-box', WebkitLineClamp: 2, WebkitBoxOrient: 'vertical', overflow: 'hidden' }}>{q.item.productName}</span>
      <span style={{ fontSize: 12, color: token.colorTextSecondary }}>{optionsLabel(q.item) || q.item.sku}</span>
      <Flex justify="space-between" align="baseline" style={{ marginTop: 'auto' }}>
        <span className="money" style={{ fontSize: 15, fontWeight: 700, color: token.colorTextHeading }}>{shortAmount(q.item.price)}</span>
        <span style={{ fontSize: 12, color: out ? token.colorError : low ? token.colorWarningText : token.colorTextTertiary }}>
          {out ? 'None left' : `${q.stock} left`}
        </span>
      </Flex>
    </button>
  );
}

/**
 * The customer-facing figure: what to pay, set large on the dark panel the way a
 * shop's pole display shows it, with the working above it in small type.
 */
export function TotalDisplay({ total, rows, pieces }: { total: number; rows: { label: string; value: string; good?: boolean }[]; pieces: number }) {
  return (
    <div style={{
      borderRadius: 14, padding: '18px 20px 16px', background: 'var(--app-sidebar-bg)', color: 'var(--app-sidebar-text)',
      boxShadow: 'inset 0 0 0 1px rgba(255,255,255,0.06)',
    }}>
      <Flex vertical gap={4} style={{ fontSize: 13, color: 'var(--app-sidebar-text-muted)' }}>
        {rows.map((r) => (
          <Flex key={r.label} justify="space-between">
            <span>{r.label}</span>
            <span className="money" style={{ color: r.good ? '#7ee2a8' : undefined }}>{r.value}</span>
          </Flex>
        ))}
      </Flex>
      <div style={{ height: 1, background: 'rgba(255,255,255,0.10)', margin: '12px 0 10px' }} />
      <Flex justify="space-between" align="flex-end">
        <span style={{ fontSize: 13, color: 'var(--app-sidebar-text-muted)', paddingBottom: 8 }}>
          To pay{pieces ? ` for ${pieces} piece${pieces === 1 ? '' : 's'}` : ''}
        </span>
        <span className="money" style={{ fontSize: 44, lineHeight: 1, fontWeight: 700, letterSpacing: '-0.02em',
          fontVariantNumeric: 'tabular-nums', color: 'var(--app-sidebar-icon-active, #fff)' }}>
          <span style={{ fontSize: 20, fontWeight: 600, marginRight: 6, opacity: 0.7 }}>Rs</span>{shortAmount(total)}
        </span>
      </Flex>
    </div>
  );
}

const ICON: Record<string, LucideIcon> = {
  CASH: Banknote, CARD: CreditCard, WALLET: Smartphone, BANK: Landmark, CREDIT: BookUser, STORE_CREDIT: Ticket,
};

/** Cash first and largest (most bills); the other ways to pay in a compact grid below. */
export function MethodPicker({ methods, value, onChange }: { methods: PaymentMethodRef[]; value: string; onChange: (code: string) => void }) {
  const { token } = theme.useToken();
  const cash = methods.find((m) => m.kind === 'CASH');
  const others = methods.filter((m) => m !== cash);
  const tile = (m: PaymentMethodRef, big: boolean) => {
    const Icon = ICON[m.kind] ?? CreditCard;
    const on = value === m.code;
    return (
      <button key={m.code} type="button" className="till-press" onClick={() => onChange(m.code)} aria-pressed={on}
        style={{
          all: 'unset', boxSizing: 'border-box', cursor: 'pointer', display: 'flex', alignItems: 'center',
          justifyContent: big ? 'flex-start' : 'center', gap: big ? 12 : 6, flexDirection: big ? 'row' : 'column',
          height: big ? 54 : 58, padding: big ? '0 16px' : '6px 4px', borderRadius: 10, textAlign: 'center',
          fontSize: big ? 16 : 12, fontWeight: 600,
          background: on ? token.colorPrimaryBg : token.colorBgContainer,
          color: on ? token.colorPrimaryText : token.colorText,
          border: `${on ? 2 : 1}px solid ${on ? token.colorPrimary : token.colorBorder}`,
        }}>
        <Icon size={big ? 22 : 18} strokeWidth={1.75} />
        <span style={{ lineHeight: 1.15 }}>{m.kind === 'STORE_CREDIT' ? 'Credit note' : m.name}</span>
      </button>
    );
  };
  return (
    <Flex vertical gap={8}>
      {cash && tile(cash, true)}
      <div style={{ display: 'grid', gridTemplateColumns: `repeat(${Math.min(others.length, 3)}, minmax(0, 1fr))`, gap: 8 }}>
        {others.map((m) => tile(m, false))}
      </div>
    </Flex>
  );
}
