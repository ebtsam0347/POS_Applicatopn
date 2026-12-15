import { useMemo, useState } from 'react';
import { AutoComplete, Button, Card, Empty, Flex, InputNumber, Table, Typography } from 'antd';
import { useQuery } from '@tanstack/react-query';
import bwipjs from 'bwip-js/browser';
import { Printer, Trash2 } from 'lucide-react';
import { http } from '@/lib/http';
import { rupees } from '@/lib/format';
import { useDebounced } from '@/lib/use-debounced';
import { PageHeader } from '@/components/PageHeader';
import { optionsLabel, type VariantLookup } from './api';

type Line = { item: VariantLookup; copies: number };

/** EAN-13 when the code is one, otherwise Code 128. Returns SVG markup made locally. */
function barcodeSvg(code: string): string {
  const ean = /^\d{13}$/.test(code);
  try {
    return bwipjs.toSVG({
      bcid: ean ? 'ean13' : 'code128',
      text: code,
      height: 10,
      includetext: true,
      textxalign: 'center',
      textsize: 8,
    });
  } catch {
    return '';
  }
}

/**
 * Prints 50 × 30 mm barcode stickers on a thermal label printer through the
 * browser's print dialog: pick the label printer and set margins to none.
 */
export function LabelsPage() {
  const [search, setSearch] = useState('');
  const [lines, setLines] = useState<Line[]>([]);
  const term = useDebounced(search, 250);

  const found = useQuery({
    queryKey: ['variant-search', term],
    queryFn: () => http.get<VariantLookup[]>(`/catalog/variants?q=${encodeURIComponent(term)}`),
    enabled: term.trim().length >= 2,
  });

  const add = (v: VariantLookup) => {
    setLines((ls) => ls.some((l) => l.item.variantId === v.variantId)
      ? ls.map((l) => (l.item.variantId === v.variantId ? { ...l, copies: l.copies + 1 } : l))
      : [...ls, { item: v, copies: 1 }]);
    setSearch('');
  };

  const total = lines.reduce((n, l) => n + l.copies, 0);
  const labels = useMemo(() => lines.flatMap((l) => {
    const svg = barcodeSvg(l.item.barcode);
    return Array.from({ length: l.copies }, (_, i) => ({ key: `${l.item.variantId}-${i}`, item: l.item, svg }));
  }), [lines]);

  return (
    <>
      <div className="no-print">
        <PageHeader title="Barcode labels" description="50 × 30 mm stickers. Pick the label printer in the print window and set margins to none."
          actions={<Button type="primary" icon={<Printer size={16} />} disabled={!total} onClick={() => window.print()}>
            Print {total || ''} label{total === 1 ? '' : 's'}
          </Button>} />
        <Card>
          <AutoComplete value={search} onChange={setSearch} style={{ width: '100%', maxWidth: 520 }}
            placeholder="Search by name, article or SKU, or scan a barcode"
            options={(found.data ?? []).map((v) => ({
              value: String(v.variantId),
              label: `${v.productName} — ${optionsLabel(v)} · ${rupees(v.price)}`,
            }))}
            onSelect={(id: string) => {
              const v = found.data?.find((x) => String(x.variantId) === id);
              if (v) add(v);
            }} />
          <Table<Line> rowKey={(l) => l.item.variantId} dataSource={lines} pagination={false} style={{ marginTop: 16 }}
            locale={{ emptyText: <Empty description="Search above to add items" /> }}
            columns={[
              { title: 'Item', key: 'i', render: (_, l) => `${l.item.productName} — ${optionsLabel(l.item)}` },
              { title: 'Barcode', key: 'b', render: (_, l) => <span style={{ fontFamily: 'ui-monospace, monospace' }}>{l.item.barcode}</span> },
              { title: 'Price', key: 'p', align: 'right', render: (_, l) => rupees(l.item.price) },
              {
                title: 'Copies', key: 'c', width: 120, render: (_, l) => (
                  <InputNumber min={1} max={500} value={l.copies} style={{ width: 90 }}
                    onChange={(n) => setLines((ls) => ls.map((x) => (x.item.variantId === l.item.variantId ? { ...x, copies: Number(n) || 1 } : x)))} />
                ),
              },
              {
                key: 'x', width: 56, render: (_, l) => (
                  <Button type="text" aria-label="Remove" icon={<Trash2 size={16} />}
                    onClick={() => setLines((ls) => ls.filter((x) => x.item.variantId !== l.item.variantId))} />
                ),
              },
            ]} />
        </Card>
        {labels.length > 0 && (
          <>
            <Typography.Title level={5} style={{ marginTop: 24 }}>Preview</Typography.Title>
            <Flex wrap gap={12}>
              {labels.slice(0, 12).map((l) => <Label key={l.key} item={l.item} svg={l.svg} />)}
              {labels.length > 12 && <Typography.Text type="secondary">…and {labels.length - 12} more</Typography.Text>}
            </Flex>
          </>
        )}
      </div>
      <div className="label-sheet">
        {labels.map((l) => <Label key={l.key} item={l.item} svg={l.svg} />)}
      </div>
    </>
  );
}

function Label({ item, svg }: { item: VariantLookup; svg: string }) {
  return (
    <div className="label">
      <div className="label-name">{item.productName}</div>
      <div className="label-row">
        <span>{optionsLabel(item)}</span>
        <strong>{rupees(item.price)}</strong>
      </div>
      <div className="label-code" dangerouslySetInnerHTML={{ __html: svg }} />
    </div>
  );
}
