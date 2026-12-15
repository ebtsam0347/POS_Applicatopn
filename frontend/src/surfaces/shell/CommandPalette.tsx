// Ctrl+K palette: jump to any page, start a create-action, or find a
// product by name, article, SKU or a scanned barcode.

import { useEffect, useMemo, useState, type KeyboardEvent } from 'react';
import { Input, Modal, theme as antdTheme } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { useNavigate } from '@tanstack/react-router';
import { Loader2, Search, Shirt } from 'lucide-react';
import { canDo, useAbility, useAuth } from '@/auth';
import { http, useDebounced } from '@/lib';
import { rupees } from '@/lib/format';
import { KbdHint } from '@/components/KbdHint';
import type { VariantLookup } from '@/pages/catalog/api';
import { buildPaletteEntries, type PaletteEntry, type PaletteGroup } from './palette-entries';
import { usePaletteStore } from './palette-store';

const { useToken } = antdTheme;

type RenderEntry = PaletteEntry & { staticKey?: string };

export function CommandPalette({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { token } = useToken();
  const navigate = useNavigate();
  const ability = useAbility();
  const { user } = useAuth();
  const recents = usePaletteStore((s) => s.recents);
  const syncRecents = usePaletteStore((s) => s.syncRecents);
  const pushRecent = usePaletteStore((s) => s.pushRecent);
  const [query, setQuery] = useState('');
  const [activeIndex, setActiveIndex] = useState(0);
  const term = useDebounced(query.trim(), 200);
  const canSearchProducts = canDo(ability, 'catalog.products.read');

  useEffect(() => {
    if (open) {
      setQuery('');
      setActiveIndex(0);
      syncRecents(user?.id);
    }
  }, [open, user?.id, syncRecents]);

  const statics = useMemo(() => buildPaletteEntries(ability), [ability]);

  const products = useQuery({
    queryKey: ['palette', 'variants', term],
    queryFn: () => http.get<VariantLookup[]>(`/catalog/variants?q=${encodeURIComponent(term)}&limit=8`),
    enabled: open && canSearchProducts && term.length >= 2,
    staleTime: 30_000,
  });

  const visible: RenderEntry[] = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) {
      const recent = recents
        .filter((r) => r.kind === 'static')
        .map((r) => statics.find((s) => s.key === (r as { key: string }).key))
        .filter((e): e is PaletteEntry => !!e)
        .map((e) => ({ ...e, group: 'Recent' as PaletteGroup, staticKey: e.key }));
      const recentKeys = new Set(recent.map((r) => r.key));
      return [...recent, ...statics.filter((s) => !recentKeys.has(s.key)).map((s) => ({ ...s, staticKey: s.key }))];
    }
    const matched = statics
      .filter((s) => s.label.toLowerCase().includes(q) || (s.hint ?? '').toLowerCase().includes(q))
      .map((s) => ({ ...s, staticKey: s.key }));
    const hits: RenderEntry[] = (products.data ?? []).map((v) => ({
      key: `variant-${v.variantId}`,
      label: `${v.productName} — ${[v.colour, v.size].filter(Boolean).join(' / ')}`,
      hint: `${v.sku} · ${rupees(v.price)}`,
      icon: Shirt,
      group: 'Products',
      to: `/catalog/products?open=${v.productId}`,
    }));
    return [...matched, ...hits];
  }, [query, statics, recents, products.data]);

  const grouped = useMemo(() => {
    const map = new Map<PaletteGroup, RenderEntry[]>();
    for (const e of visible) map.set(e.group, [...(map.get(e.group) ?? []), e]);
    return [...map.entries()];
  }, [visible]);

  useEffect(() => {
    if (activeIndex >= visible.length) setActiveIndex(0);
  }, [visible.length, activeIndex]);

  const select = (entry: RenderEntry) => {
    if (entry.staticKey) pushRecent(user?.id, { kind: 'static', key: entry.staticKey });
    onClose();
    void navigate({ href: entry.to });
  };

  const onKeyDown = (e: KeyboardEvent<HTMLDivElement>) => {
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      setActiveIndex((i) => (visible.length ? (i + 1) % visible.length : 0));
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setActiveIndex((i) => (visible.length ? (i - 1 + visible.length) % visible.length : 0));
    } else if (e.key === 'Enter') {
      e.preventDefault();
      const entry = visible[activeIndex];
      if (entry) select(entry);
    }
  };

  const searching = canSearchProducts && term.length >= 2 && products.isFetching;
  let runningIndex = 0;

  return (
    <Modal open={open} onCancel={onClose} footer={null} closable={false} destroyOnHidden width={620} styles={{ body: { padding: 0 } }}>
      <div onKeyDown={onKeyDown}>
        <div style={{ padding: '14px 16px', borderBottom: `1px solid ${token.colorBorderSecondary}` }}>
          <Input
            autoFocus
            variant="borderless"
            size="large"
            placeholder="Go to a page, or find a product by name, SKU or barcode…"
            prefix={
              searching ? (
                <Loader2 size={16} strokeWidth={1.75} color={token.colorTextTertiary} style={{ animation: 'pos-spin 800ms linear infinite' }} />
              ) : (
                <Search size={16} strokeWidth={1.75} color={token.colorTextTertiary} />
              )
            }
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            styles={{ input: { fontSize: 15 } }}
          />
          <style>{'@keyframes pos-spin { to { transform: rotate(360deg); } }'}</style>
        </div>
        <div style={{ maxHeight: 420, overflowY: 'auto', padding: 8 }}>
          {visible.length === 0 && (
            <div style={{ padding: '32px 12px', textAlign: 'center', color: token.colorTextTertiary, fontSize: 13 }}>
              {searching ? 'Searching…' : `Nothing matches "${query}"`}
            </div>
          )}
          {grouped.map(([group, entries]) => (
            <div key={group} style={{ marginBottom: 4 }}>
              <div style={{ fontSize: 11, fontWeight: 600, letterSpacing: '0.08em', textTransform: 'uppercase', color: token.colorTextTertiary, padding: '8px 10px 4px' }}>
                {group}
              </div>
              <ul style={{ listStyle: 'none', margin: 0, padding: 0 }}>
                {entries.map((entry) => {
                  const Icon = entry.icon;
                  const itemIndex = runningIndex++;
                  const isActive = itemIndex === activeIndex;
                  return (
                    <li key={`${group}-${entry.key}`}>
                      <button
                        type="button"
                        onClick={() => select(entry)}
                        onMouseEnter={() => setActiveIndex(itemIndex)}
                        style={{
                          display: 'flex', alignItems: 'center', gap: 12, width: '100%', padding: '8px 10px',
                          borderRadius: 8, border: 'none', background: isActive ? token.colorFillTertiary : 'transparent',
                          cursor: 'pointer', color: token.colorText, textAlign: 'left', transition: 'background 120ms',
                        }}
                      >
                        <Icon size={16} strokeWidth={1.75} color={token.colorTextSecondary} />
                        <span style={{ flex: 1, fontSize: 13, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                          {entry.label}
                        </span>
                        {entry.hint && <span style={{ fontSize: 11, color: token.colorTextTertiary }}>{entry.hint}</span>}
                      </button>
                    </li>
                  );
                })}
              </ul>
            </div>
          ))}
        </div>
        <div
          style={{
            display: 'flex', alignItems: 'center', gap: 16, padding: '8px 14px', fontSize: 11,
            borderTop: `1px solid ${token.colorBorderSecondary}`, color: token.colorTextTertiary, background: token.colorFillQuaternary,
          }}
        >
          <Hint label="Move" keys={['↑', '↓']} />
          <Hint label="Open" keys="↵" />
          <Hint label="Close" keys="esc" />
        </div>
      </div>
    </Modal>
  );
}

function Hint({ label, keys }: { label: string; keys: string | string[] }) {
  return (
    <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
      <KbdHint keys={keys} size="sm" />
      <span>{label}</span>
    </span>
  );
}
