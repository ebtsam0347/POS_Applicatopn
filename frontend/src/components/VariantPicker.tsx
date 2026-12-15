import { useState } from 'react';
import { App, AutoComplete } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { http } from '@/lib/http';
import { errorMessage } from '@/lib/api-error';
import { rupees } from '@/lib/format';
import { useDebounced } from '@/lib/use-debounced';
import { optionsLabel, type VariantLookup } from '@/pages/catalog/api';

/**
 * Type to search, or scan a barcode and press Enter (scanners send Enter).
 * Calls onPick with the item and clears itself for the next scan.
 */
export function VariantPicker({ onPick, placeholder, autoFocus }: {
  onPick: (v: VariantLookup) => void; placeholder?: string; autoFocus?: boolean;
}) {
  const { message } = App.useApp();
  const [text, setText] = useState('');
  const term = useDebounced(text, 250);
  const found = useQuery({
    queryKey: ['variant-search', term],
    queryFn: () => http.get<VariantLookup[]>(`/catalog/variants?q=${encodeURIComponent(term)}`),
    enabled: term.trim().length >= 2,
  });

  const scan = async () => {
    const code = text.trim();
    if (!code) return;
    try {
      onPick(await http.get<VariantLookup>(`/catalog/variants/lookup?code=${encodeURIComponent(code)}`));
      setText('');
    } catch (e) {
      message.error(errorMessage(e));
    }
  };

  return (
    <AutoComplete value={text} onChange={setText} autoFocus={autoFocus} style={{ width: '100%', maxWidth: 560 }}
      placeholder={placeholder ?? 'Scan a barcode or search by name / SKU'}
      options={(found.data ?? []).map((v) => ({
        value: String(v.variantId), label: `${v.productName} — ${optionsLabel(v)} · ${v.sku} · ${rupees(v.price)}`,
      }))}
      onSelect={(id: string) => {
        const v = found.data?.find((x) => String(x.variantId) === id);
        if (v) { onPick(v); setText(''); }
      }}
      onInputKeyDown={(e) => {
        if (e.key === 'Enter' && !(found.data ?? []).length) { e.preventDefault(); void scan(); }
      }} />
  );
}
