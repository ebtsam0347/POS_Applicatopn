import type { ReactNode } from 'react';
import { Flex, Skeleton, theme } from 'antd';
import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Banknote, Check, CreditCard, Plus, ReceiptText, Star } from 'lucide-react';
import { http } from '@/lib/http';
import { shortAmount } from '@/lib/format';
import { KbdHint } from '@/components/KbdHint';
import { optionsLabel } from '@/pages/catalog/api';
import type { Invoice, PaymentMethodRef } from './api';

import { CategoryTabs, type QuickItem } from './TillPicker';
import { METHOD_LOOK, categoryLook } from './tillLook';

/**
 * What fills the bill area while it is empty: a product grid, like the shelf in front of
 * the cashier. Best sellers first, topped up with what is in stock; category tabs narrow it.
 */
export function EmptyBill({ onPick }: { onPick: (q: QuickItem) => void }) {
  const { token } = theme.useToken();
  const [cat, setCat] = useState<number | null>(null);
  const quick = useQuery({
    queryKey: ['till-quick-items', cat],
    queryFn: () => http.get<QuickItem[]>(`/sales/till/quick-items${cat ? `?category=${cat}` : ''}`),
    staleTime: 5 * 60_000,
    retry: false,
  });
  // A product in several sizes shows once: its card opens the size picker.
  const seen = new Set<number>();
  const items = (quick.data ?? []).filter((q) => q.variants <= 1 || (!seen.has(q.item.productId) && !!seen.add(q.item.productId)));
  return (
    <div style={{ padding: '14px 18px 12px', display: 'flex', flexDirection: 'column', gap: 14, minHeight: '100%', boxSizing: 'border-box' }}>
      <Flex align="center" gap={12} wrap>
        <div style={{ flex: 1, minWidth: 0 }}><CategoryTabs value={cat} onChange={setCat} /></div>
        <span style={{ fontSize: 12, color: token.colorTextTertiary }}>Tap a product, or scan its barcode</span>
      </Flex>
      {quick.isLoading ? <Skeleton active paragraph={{ rows: 4 }} /> : items.length === 0 ? (
        <Flex vertical align="center" justify="center" gap={8} style={{ flex: 1, color: token.colorTextTertiary, fontSize: 13 }}>
          <ReceiptText size={30} strokeWidth={1.5} />
          Nothing in stock here yet. Scan a barcode to start the bill.
        </Flex>
      ) : (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(196px, 1fr))', gap: 12, alignContent: 'start' }}>
          {items.map((q) => <ProductCard key={q.item.variantId} q={q} onPick={onPick} />)}
        </div>
      )}
      <div style={{ flex: 1 }} />
      <Flex wrap gap={16} style={{ fontSize: 12, color: token.colorTextTertiary, paddingTop: 10, borderTop: `1px dashed ${token.colorBorderSecondary}` }}>
        <span><KbdHint keys="F2" /> Scan</span>
        <span><KbdHint keys="F6" /> Customer</span>
        <span><KbdHint keys="F4" /> Hold</span>
        <span><KbdHint keys="F8" /> Pay</span>
        <span><KbdHint keys="Esc" /> Clear</span>
      </Flex>
    </div>
  );
}

/** Two letters standing in for a product photo: "Premium Full-Zip Bomber Jacket" → "PB". */
function monogramOf(name: string): string {
  const words = name.replace(/[^A-Za-z0-9 ]/g, ' ').split(/\s+/).filter((w) => w.length > 1);
  if (words.length === 0) return name.slice(0, 2).toUpperCase();
  const last = words[words.length - 1];
  return (words[0][0] + (words.length > 1 ? last[0] : words[0][1] ?? '')).toUpperCase();
}

/**
 * A product on the shelf: a swatch in its category's colour with its monogram on the
 * grid pattern, then name, sizes, price and stock. The whole card is the button.
 */
function ProductCard({ q, onPick }: { q: QuickItem; onPick: (q: QuickItem) => void }) {
  const { token } = theme.useToken();
  const look = categoryLook(q.category);
  const out = q.stock <= 0;
  const low = !out && q.stock <= 3;
  const meta = [q.variants > 1 ? `${q.variants} sizes` : optionsLabel(q.item), q.category].filter(Boolean).join(' · ');
  return (
    <button type="button" className="till-tile till-press" onClick={() => onPick(q)} aria-label={`${q.item.productName}, Rs ${shortAmount(q.item.price)}`}
      style={{
        all: 'unset', boxSizing: 'border-box', cursor: 'pointer', display: 'flex', flexDirection: 'column', overflow: 'hidden',
        borderRadius: 14, background: token.colorBgElevated, border: `1px solid ${token.colorBorderSecondary}`, opacity: out ? 0.6 : 1,
      }}>
      <span style={{
        position: 'relative', height: 92, display: 'grid', placeItems: 'center',
        background: `linear-gradient(0deg, color-mix(in srgb, ${look.color} 10%, transparent), color-mix(in srgb, ${look.color} 10%, transparent)), `
          + `repeating-linear-gradient(0deg, color-mix(in srgb, ${look.color} 9%, transparent) 0 1px, transparent 1px 18px), `
          + `repeating-linear-gradient(90deg, color-mix(in srgb, ${look.color} 9%, transparent) 0 1px, transparent 1px 18px)`,
      }}>
        <span style={{ fontSize: 34, fontWeight: 800, letterSpacing: '0.02em', color: look.color, opacity: 0.9 }}>{monogramOf(q.item.productName)}</span>
        <span style={{ position: 'absolute', top: 8, left: 8, width: 26, height: 26, borderRadius: 8, display: 'grid', placeItems: 'center',
          background: token.colorBgElevated, color: look.color, boxShadow: '0 1px 2px rgba(0,0,0,0.08)' }}>
          <look.Icon size={14} strokeWidth={2} />
        </span>
        <span style={{ position: 'absolute', top: 8, right: 8, display: 'inline-flex', alignItems: 'center', gap: 5, padding: '3px 8px',
          borderRadius: 999, fontSize: 11, fontWeight: 600, background: token.colorBgElevated, boxShadow: '0 1px 2px rgba(0,0,0,0.08)',
          color: out ? token.colorErrorText : low ? token.colorWarningText : token.colorTextSecondary }}>
          <span style={{ width: 6, height: 6, borderRadius: 99, background: out ? token.colorError : low ? token.colorWarning : token.colorSuccess }} />
          {out ? 'Out of stock' : low ? `Only ${q.stock} left` : `${q.stock} in stock`}
        </span>
      </span>
      <span style={{ padding: '10px 12px 12px', display: 'flex', flexDirection: 'column', gap: 3, flex: 1 }}>
        <span style={{ fontSize: 14, fontWeight: 600, lineHeight: 1.3, color: token.colorTextHeading,
          display: '-webkit-box', WebkitLineClamp: 2, WebkitBoxOrient: 'vertical', overflow: 'hidden' }}>{q.item.productName}</span>
        <span style={{ fontSize: 12, color: token.colorTextTertiary, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{meta}</span>
        <span style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginTop: 'auto', paddingTop: 8 }}>
          <span className="money" style={{ fontSize: 17, fontWeight: 800, color: token.colorTextHeading }}>
            <span style={{ fontSize: 11, fontWeight: 600, color: token.colorTextTertiary, marginRight: 3 }}>Rs</span>{shortAmount(q.item.price)}
          </span>
          <span className="till-add" aria-hidden style={{ width: 30, height: 30, borderRadius: 99, display: 'grid', placeItems: 'center',
            background: token.colorPrimary, color: '#fff' }}><Plus size={16} strokeWidth={2.5} /></span>
        </span>
      </span>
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
    <div style={{ position: 'relative', padding: '18px 16px 14px', borderBottom: `1px solid ${token.colorBorderSecondary}`,
      background: `linear-gradient(180deg, color-mix(in srgb, ${token.colorPrimary} 5%, ${token.colorBgElevated}), ${token.colorBgElevated})` }}>
      <span aria-hidden style={{ position: 'absolute', inset: '0 0 auto 0', height: 3,
        background: 'linear-gradient(90deg, var(--app-accent-grad-from), var(--app-accent-grad-to))' }} />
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
          <Flex align="center" gap={6} style={{ fontSize: 13, fontWeight: 600, color: token.colorTextHeading }}>
            <ReceiptText size={15} color={token.colorPrimary} /> Total
          </Flex>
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

/** Every way to pay as an even grid of quiet buttons; cash comes first, the chosen one is outlined. */
export function MethodPicker({ methods, value, onChange }: { methods: PaymentMethodRef[]; value: string; onChange: (code: string) => void }) {
  const { token } = theme.useToken();
  const ordered = [...methods].sort((a, b) => Number(b.kind === 'CASH') - Number(a.kind === 'CASH'));
  return (
    <div role="radiogroup" aria-label="Way to pay" style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 6 }}>
      {ordered.map((m) => {
        const look = methodLook(m.kind, m.name);
        const on = value === m.code;
        return (
          <button key={m.code} type="button" role="radio" aria-checked={on} className="till-press till-method" onClick={() => onChange(m.code)}
            style={{
              all: 'unset', boxSizing: 'border-box', cursor: 'pointer', display: 'flex', alignItems: 'center', gap: 10,
              height: 44, padding: '0 10px 0 6px', borderRadius: 10, fontSize: 13, fontWeight: on ? 600 : 500,
              background: on ? `color-mix(in srgb, ${look.color} 8%, ${token.colorBgElevated})` : token.colorBgElevated,
              color: on ? look.color : token.colorText,
              border: `1px solid ${on ? look.color : token.colorBorderSecondary}`,
              boxShadow: on ? `0 0 0 3px color-mix(in srgb, ${look.color} 18%, transparent)` : undefined,
            }}>
            <span style={{
              width: 30, height: 30, borderRadius: 8, display: 'grid', placeItems: 'center', flexShrink: 0,
              color: on ? '#fff' : look.color, background: on ? look.color : `color-mix(in srgb, ${look.color} 12%, transparent)`,
            }}><look.Icon size={16} strokeWidth={2} /></span>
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

/** The method's icon and hue; the two wallets get hues of their own so they are not confused. */
function methodLook(kind: string, name: string) {
  const base = METHOD_LOOK[kind] ?? { Icon: CreditCard, color: '#6B6157' };
  if (/jazz/i.test(name)) return { ...base, color: '#C2410C' };
  if (/easy/i.test(name)) return { ...base, color: '#15803D' };
  if (kind === 'CASH') return { ...base, Icon: Banknote };
  return base;
}

/**
 * Shown in the payment panel once a bill is paid: what to hand back, the points the
 * customer earned, and reprint / WhatsApp / next bill, so the cashier finishes the sale here.
 */
export function PaidCard({ invoice, actions }: { invoice: Invoice; actions: ReactNode }) {
  const { token } = theme.useToken();
  const paidBy = invoice.payments.map((p) => p.methodName).join(' + ') || 'cash';
  return (
    <Flex vertical align="center" gap={10} style={{ padding: '22px 16px 16px', textAlign: 'center' }}>
      <span className="till-pop" style={{
        width: 60, height: 60, borderRadius: 999, display: 'grid', placeItems: 'center', color: '#fff',
        background: token.colorSuccess, boxShadow: `0 0 0 8px ${token.colorSuccessBg}`,
      }}><Check size={30} strokeWidth={3} /></span>
      <span style={{ fontSize: 20, fontWeight: 700, color: token.colorTextHeading, marginTop: 4 }}>Payment received</span>
      <span style={{ fontSize: 13, color: token.colorTextSecondary }}>{invoice.invoiceNo} · paid by {paidBy}</span>
      {invoice.changeDue > 0 && (
        <Flex vertical gap={2} style={{ width: '100%', boxSizing: 'border-box', padding: 12, borderRadius: 12, background: token.colorSuccessBg }}>
          <span style={{ fontSize: 13, fontWeight: 600, color: token.colorSuccessText }}>Give back</span>
          <span className="money" style={{ fontSize: 34, fontWeight: 800, lineHeight: 1.1, color: token.colorSuccessText }}>
            Rs {shortAmount(invoice.changeDue)}
          </span>
        </Flex>
      )}
      {invoice.loyalty && invoice.loyalty.earned > 0 && (
        <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 13, fontWeight: 600, padding: '6px 12px',
          borderRadius: 999, color: token.colorWarningText, background: token.colorWarningBg }}>
          <Star size={13} fill="currentColor" /> {invoice.customerName?.split(' ')[0] ?? 'Customer'} earned {invoice.loyalty.earned} points
        </span>
      )}
      <Flex vertical gap={8} style={{ width: '100%', marginTop: 6 }}>{actions}</Flex>
    </Flex>
  );
}
