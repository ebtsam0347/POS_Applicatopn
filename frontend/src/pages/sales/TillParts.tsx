import type { ReactNode } from 'react';
import { Flex, Skeleton, theme } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { Banknote, BookUser, Check, CreditCard, Landmark, Smartphone, Ticket, type LucideIcon } from 'lucide-react';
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
            <span style={{ fontSize: 14, fontWeight: 600, color: token.colorTextHeading }}>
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
  const dot = out ? token.colorError : low ? token.colorWarning : token.colorSuccess;
  return (
    <button type="button" className="till-tile till-press" onClick={() => onPick(q.item)}
      style={{
        all: 'unset', boxSizing: 'border-box', cursor: 'pointer', display: 'flex', flexDirection: 'column', gap: 4,
        padding: '12px 14px', borderRadius: 10, minHeight: 96,
        background: token.colorBgElevated, border: `1px solid ${token.colorBorderSecondary}`,
      }}>
      <span style={{ fontSize: 13.5, fontWeight: 600, lineHeight: 1.3, color: token.colorText,
        display: '-webkit-box', WebkitLineClamp: 2, WebkitBoxOrient: 'vertical', overflow: 'hidden' }}>{q.item.productName}</span>
      <span style={{ fontSize: 12, color: token.colorTextTertiary }}>{optionsLabel(q.item) || q.item.sku}</span>
      <Flex justify="space-between" align="center" style={{ marginTop: 'auto', paddingTop: 6 }}>
        <span className="money" style={{ fontSize: 15, fontWeight: 600, color: token.colorTextHeading }}>
          <span style={{ fontSize: 11, fontWeight: 500, color: token.colorTextTertiary, marginRight: 3 }}>Rs</span>{shortAmount(q.item.price)}
        </span>
        <span style={{ display: 'inline-flex', alignItems: 'center', gap: 5, fontSize: 11.5,
          color: out ? token.colorErrorText : low ? token.colorWarningText : token.colorTextTertiary }}>
          <span aria-hidden style={{ width: 6, height: 6, borderRadius: 999, background: dot }} />
          {out ? 'Out of stock' : `${q.stock} in stock`}
        </span>
      </Flex>
    </button>
  );
}

/**
 * The figure the customer pays, set large in the page's own ink, with the working
 * (full price, discount, points, rounding) in small type above it.
 */
export function TotalDisplay({ total, rows, pieces }: { total: number; rows: { label: string; value: string; good?: boolean }[]; pieces: number }) {
  const { token } = theme.useToken();
  const shown = rows.filter((r) => r.label !== 'Items at full price' || rows.length > 1);
  return (
    <div style={{ padding: '16px 16px 14px', borderBottom: `1px solid ${token.colorBorderSecondary}`,
      background: `linear-gradient(180deg, ${token.colorBgLayout}, ${token.colorBgElevated})` }}>
      {shown.length > 0 && (
        <Flex vertical gap={4} style={{ fontSize: 13, color: token.colorTextSecondary, marginBottom: 10 }}>
          {shown.map((r) => (
            <Flex key={r.label} justify="space-between">
              <span>{r.label}</span>
              <span className="money" style={{ color: r.good ? token.colorSuccessText : undefined }}>{r.value}</span>
            </Flex>
          ))}
        </Flex>
      )}
      <Flex justify="space-between" align="flex-end" gap={12}>
        <Flex vertical gap={2} style={{ paddingBottom: 6 }}>
          <span style={{ fontSize: 13, fontWeight: 600, color: token.colorTextHeading }}>Total</span>
          <span style={{ fontSize: 12, color: token.colorTextTertiary }}>
            {pieces ? `${pieces} piece${pieces === 1 ? '' : 's'}` : 'No items yet'}
          </span>
        </Flex>
        <span className="money" style={{ fontSize: 40, lineHeight: 1, fontWeight: 700, letterSpacing: '-0.025em',
          color: total > 0 ? token.colorTextHeading : token.colorTextQuaternary }}>
          <span style={{ fontSize: 16, fontWeight: 500, marginRight: 6, color: token.colorTextTertiary, letterSpacing: 0 }}>Rs</span>{shortAmount(total)}
        </span>
      </Flex>
    </div>
  );
}

const ICON: Record<string, LucideIcon> = {
  CASH: Banknote, CARD: CreditCard, WALLET: Smartphone, BANK: Landmark, CREDIT: BookUser, STORE_CREDIT: Ticket,
};

/** Every way to pay as an even grid of quiet buttons; cash comes first, the chosen one is outlined. */
export function MethodPicker({ methods, value, onChange }: { methods: PaymentMethodRef[]; value: string; onChange: (code: string) => void }) {
  const { token } = theme.useToken();
  const ordered = [...methods].sort((a, b) => Number(b.kind === 'CASH') - Number(a.kind === 'CASH'));
  return (
    <div role="radiogroup" aria-label="Way to pay" style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 6 }}>
      {ordered.map((m) => {
        const Icon = ICON[m.kind] ?? CreditCard;
        const on = value === m.code;
        return (
          <button key={m.code} type="button" role="radio" aria-checked={on} className="till-press till-method" onClick={() => onChange(m.code)}
            style={{
              all: 'unset', boxSizing: 'border-box', cursor: 'pointer', display: 'flex', alignItems: 'center', gap: 10,
              height: 42, padding: '0 12px', borderRadius: 8, fontSize: 13, fontWeight: on ? 600 : 500,
              background: on ? token.colorBgElevated : token.colorBgContainer,
              color: on ? token.colorPrimary : token.colorText,
              border: `1px solid ${on ? token.colorPrimary : token.colorBorderSecondary}`,
              boxShadow: on ? `0 0 0 3px var(--app-accent-glow)` : undefined,
            }}>
            <Icon size={17} strokeWidth={1.75} color={on ? token.colorPrimary : token.colorTextTertiary} />
            <span style={{ flex: 1, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
              {m.kind === 'STORE_CREDIT' ? 'Credit note' : m.name}
            </span>
            {on && <Check size={15} strokeWidth={2.25} />}
          </button>
        );
      })}
    </div>
  );
}
