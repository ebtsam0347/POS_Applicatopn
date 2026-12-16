import { useMemo } from 'react';
import { Flex, Modal, Skeleton, theme } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { LayoutGrid, Sparkles, type LucideIcon } from 'lucide-react';
import { http } from '@/lib/http';
import { shortAmount } from '@/lib/format';
import type { VariantLookup } from '@/pages/catalog/api';
import { categoryLook, swatch } from './tillLook';

export type QuickItem = { item: VariantLookup; stock: number; sold: number; variants: number; category: string | null };
type TillCategory = { id: number; name: string; inStock: number };

/** A small rounded square in the category's hue with its icon: used on tabs, tiles and bill lines. */
export function CategoryBadge({ name, size = 28 }: { name: string | null | undefined; size?: number }) {
  const { color, Icon } = categoryLook(name);
  return (
    <span aria-hidden style={{
      width: size, height: size, borderRadius: size * 0.3, flexShrink: 0, display: 'grid', placeItems: 'center',
      color, background: `color-mix(in srgb, ${color} 12%, transparent)`,
    }}>
      <Icon size={Math.round(size * 0.55)} strokeWidth={1.9} />
    </span>
  );
}

/** "Best sellers" plus one tab per category that has stock here. */
export function CategoryTabs({ value, onChange }: { value: number | null; onChange: (id: number | null) => void }) {
  const { token } = theme.useToken();
  const cats = useQuery({
    queryKey: ['till-categories'],
    queryFn: () => http.get<TillCategory[]>('/sales/till/categories'),
    staleTime: 5 * 60_000,
    retry: false,
  });
  const tab = (id: number | null, label: string, count: number | null, look: { color: string; Icon: LucideIcon }) => {
    const on = value === id;
    return (
      <button key={id ?? 'top'} type="button" className="till-press till-chip" aria-pressed={on} onClick={() => onChange(id)}
        style={{
          all: 'unset', boxSizing: 'border-box', cursor: 'pointer', display: 'inline-flex', alignItems: 'center', gap: 8,
          height: 36, padding: '0 12px 0 6px', borderRadius: 999, fontSize: 13, fontWeight: on ? 600 : 500, whiteSpace: 'nowrap',
          color: on ? '#fff' : token.colorText,
          background: on ? look.color : token.colorBgElevated,
          border: `1px solid ${on ? look.color : token.colorBorderSecondary}`,
        }}>
        <span style={{
          width: 24, height: 24, borderRadius: 999, display: 'grid', placeItems: 'center',
          background: on ? 'rgba(255,255,255,0.2)' : `color-mix(in srgb, ${look.color} 12%, transparent)`,
          color: on ? '#fff' : look.color,
        }}><look.Icon size={14} strokeWidth={2} /></span>
        {label}
        {count != null && <span style={{ fontSize: 11.5, opacity: on ? 0.85 : 0.6 }}>{count}</span>}
      </button>
    );
  };
  return (
    <div className="till-tabs" role="toolbar" aria-label="Item groups">
      {tab(null, 'Best sellers', null, { color: token.colorPrimary, Icon: Sparkles })}
      {(cats.data ?? []).map((c) => tab(c.id, c.name, c.inStock, categoryLook(c.name)))}
      {cats.isSuccess && cats.data.length === 0 && (
        <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 12, color: token.colorTextTertiary }}>
          <LayoutGrid size={14} /> Give products a category to get tabs here
        </span>
      )}
    </div>
  );
}

/**
 * Pick the size and colour of a product: one row per colour, a button per size with
 * what is on the shelf. Out-of-stock sizes stay pickable (a sale may go short) but look faded.
 */
export function VariantPicker({ product, onPick, onClose }: {
  product: { id: number; name: string; category?: string | null; current?: number } | null;
  onPick: (v: VariantLookup) => void;
  onClose: () => void;
}) {
  const { token } = theme.useToken();
  const list = useQuery({
    queryKey: ['till-variants', product?.id],
    queryFn: () => http.get<QuickItem[]>(`/sales/till/products/${product!.id}/variants`),
    enabled: !!product,
    staleTime: 30_000,
  });
  const rows = useMemo(() => {
    const m = new Map<string, QuickItem[]>();
    for (const q of list.data ?? []) {
      const k = q.item.colour || '';
      m.set(k, [...(m.get(k) ?? []), q]);
    }
    return [...m.entries()];
  }, [list.data]);
  const total = (list.data ?? []).reduce((s, q) => s + Math.max(q.stock, 0), 0);
  return (
    <Modal open={!!product} onCancel={onClose} footer={null} width={560} destroyOnHidden
      title={product && (
        <Flex align="center" gap={12}>
          <CategoryBadge name={product.category} size={36} />
          <span style={{ display: 'flex', flexDirection: 'column', lineHeight: 1.25 }}>
            <span style={{ fontSize: 16 }}>{product.name}</span>
            <span style={{ fontSize: 12, fontWeight: 400, color: token.colorTextTertiary }}>
              Pick the size{rows.length > 1 ? ' and colour' : ''} · {total} in stock
            </span>
          </span>
        </Flex>
      )}>
      {list.isLoading ? <Skeleton active /> : (
        <Flex vertical gap={16} style={{ paddingTop: 4 }}>
          {rows.map(([colour, items]) => (
            <div key={colour}>
              {(rows.length > 1 || colour) && (
                <Flex align="center" gap={8} style={{ marginBottom: 8, fontSize: 13, fontWeight: 600, color: token.colorTextSecondary }}>
                  <span aria-hidden style={{ width: 12, height: 12, borderRadius: 999, border: `1px solid ${token.colorBorder}`, background: swatch(colour) }} />
                  {colour || 'Standard'}
                </Flex>
              )}
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(92px, 1fr))', gap: 8 }}>
                {items.map((q) => {
                  const out = q.stock <= 0;
                  const low = !out && q.stock <= 3;
                  const on = product?.current === q.item.variantId;
                  return (
                    <button key={q.item.variantId} type="button" className="till-press till-size" onClick={() => onPick(q.item)}
                      style={{
                        all: 'unset', boxSizing: 'border-box', cursor: 'pointer', display: 'flex', flexDirection: 'column',
                        alignItems: 'center', gap: 2, padding: '10px 6px 8px', borderRadius: 10, textAlign: 'center',
                        background: on ? `color-mix(in srgb, ${token.colorPrimary} 6%, ${token.colorBgElevated})` : token.colorBgElevated,
                        border: `1px solid ${on ? token.colorPrimary : token.colorBorder}`, opacity: out ? 0.55 : 1,
                      }}>
                      <span style={{ fontSize: 18, fontWeight: 700, color: token.colorTextHeading }}>{q.item.size || '—'}</span>
                      <span className="money" style={{ fontSize: 12, color: token.colorTextSecondary }}>Rs {shortAmount(q.item.price)}</span>
                      <span style={{
                        marginTop: 4, fontSize: 11, fontWeight: 600, padding: '1px 8px', borderRadius: 999,
                        color: out ? token.colorErrorText : low ? token.colorWarningText : token.colorSuccessText,
                        background: out ? token.colorErrorBg : low ? token.colorWarningBg : token.colorSuccessBg,
                      }}>{out ? 'None' : `${q.stock} left`}</span>
                    </button>
                  );
                })}
              </div>
            </div>
          ))}
        </Flex>
      )}
    </Modal>
  );
}
