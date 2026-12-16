import { useEffect, useMemo, useState, type ReactNode } from 'react';
import { Alert, App, Button, Card, Col, DatePicker, Flex, Input, InputNumber, Row, Select, Table, Typography } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from '@tanstack/react-router';
import dayjs, { type Dayjs } from 'dayjs';
import { ArrowRightLeft, Boxes, Plus, Trash2 } from 'lucide-react';
import { http } from '@/lib/http';
import { errorMessage } from '@/lib/api-error';
import { dateOnly, rupees } from '@/lib/format';
import { useDebounced } from '@/lib/use-debounced';
import { PageHeader } from '@/components/PageHeader';
import { StatusPill } from '@/components/StatusPill';
import type { Page } from '@/pages/admin/api';
import type { Customer } from '@/pages/sales/api';
import type { Supplier } from '@/pages/inventory/api';
import { useAccounts } from '../accounts/AccountSelect';
import { NOT_HERE, setupApi } from './api';

type AccLine = { key: number; accountId?: number; debit?: number | null; credit?: number | null };
type PartyLine = { key: number; partyId?: number; label?: string; amount?: number | null };

let seq = 100;
const key = () => ++seq;
const sum = (ns: (number | null | undefined)[]) => Math.round(ns.reduce<number>((s, n) => s + (Number(n) || 0), 0) * 100) / 100;

/** What the shop has and owes on the day it starts on the system. */
export function OpeningBalancesPage() {
  const { message, modal } = App.useApp();
  const qc = useQueryClient();
  const accounts = useAccounts();
  const status = useQuery({ queryKey: ['opening-status'], queryFn: setupApi.opening });
  const suppliers = useQuery({
    queryKey: ['suppliers', 'all'],
    queryFn: async () => (await http.get<{ items: Supplier[] }>('/suppliers?size=200&activeOnly=true')).items,
  });

  const [date, setDate] = useState<Dayjs>(dayjs());
  const [note, setNote] = useState('');
  const [accLines, setAccLines] = useState<AccLine[]>([]);
  const [supLines, setSupLines] = useState<PartyLine[]>([{ key: key() }]);
  const [custLines, setCustLines] = useState<PartyLine[]>([{ key: key() }]);
  const [error, setError] = useState<string | null>(null);

  // Start with the money accounts every shop has.
  const allowed = useMemo(() => (accounts.data ?? []).filter((a) => a.postable && a.active
    && (a.type === 'ASSET' || a.type === 'LIABILITY' || a.type === 'EQUITY') && !NOT_HERE.has(a.systemKey ?? '')), [accounts.data]);
  const [seeded, setSeeded] = useState(false);
  useEffect(() => {
    if (seeded || allowed.length === 0) return;
    const starters = ['CASH', 'BANK', 'JAZZCASH', 'EASYPAISA'];
    setAccLines(allowed.filter((a) => starters.includes(a.systemKey ?? '')).map((a) => ({ key: key(), accountId: a.id })));
    setSeeded(true);
  }, [allowed, seeded]);

  const has = sum([...accLines.map((l) => l.debit), ...custLines.map((l) => l.amount)]);
  const owes = sum([...accLines.map((l) => l.credit), ...supLines.map((l) => l.amount)]);
  const equity = Math.round((has - owes) * 100) / 100;
  const filledAcc = accLines.filter((l) => l.accountId && ((l.debit ?? 0) > 0 || (l.credit ?? 0) > 0));
  const filledSup = supLines.filter((l) => l.partyId && (l.amount ?? 0) > 0);
  const filledCust = custLines.filter((l) => l.partyId && (l.amount ?? 0) > 0);
  const ready = filledAcc.length + filledSup.length + filledCust.length > 0;

  const post = useMutation({
    mutationFn: () => setupApi.postOpening({
      date: date.format('YYYY-MM-DD'), note: note || undefined,
      accounts: filledAcc.map((l) => ({ accountId: l.accountId!, debit: l.debit || 0, credit: l.credit || 0 })),
      suppliers: filledSup.map((l) => ({ partyId: l.partyId!, amount: l.amount! })),
      customers: filledCust.map((l) => ({ partyId: l.partyId!, amount: l.amount! })),
    }),
    onSuccess: (e) => {
      message.success(`Opening balances posted as ${e.entryNo}`);
      setSeeded(false);
      setSupLines([{ key: key() }]);
      setCustLines([{ key: key() }]);
      setNote('');
      setError(null);
      void qc.invalidateQueries();
    },
    onError: (e) => setError(errorMessage(e)),
  });

  const toCapital = useMutation({
    mutationFn: () => setupApi.moveToCapital(dayjs().format('YYYY-MM-DD')),
    onSuccess: (e) => { message.success(`Moved to owner's capital (${e.entryNo})`); void qc.invalidateQueries(); },
    onError: (e) => message.error(errorMessage(e)),
  });

  const s = status.data;
  const setAcc = (k: number, p: Partial<AccLine>) => setAccLines((ls) => ls.map((l) => (l.key === k ? { ...l, ...p } : l)));

  return (
    <>
      <PageHeader eyebrow="Getting started" title="Opening balances"
        description="What the shop has and owes on the day you start using the system. Enter it once; the difference is the owner's opening equity." />

      {s && (s.entries.length > 0 || Number(s.openingEquityBalance) !== 0) && (
        <Card size="small" title="Already entered" style={{ marginBottom: 16 }}
          extra={Number(s.openingEquityBalance) !== 0 && (
            <Button icon={<ArrowRightLeft size={16} />} loading={toCapital.isPending}
              onClick={() => modal.confirm({
                title: 'Move opening equity to owner\'s capital?',
                content: `${rupees(s.openingEquityBalance)} moves from Opening balance equity to Owner's capital. Do this once every opening figure (stock too) is in.`,
                okText: 'Move it', onOk: () => toCapital.mutateAsync(),
              })}>
              Move {rupees(s.openingEquityBalance)} to capital
            </Button>
          )}>
          <Table rowKey="journalEntryId" size="small" pagination={false} dataSource={s.entries} columns={[
            { title: 'Entry', dataIndex: 'entryNo', width: 150 },
            { title: 'Date', dataIndex: 'date', width: 130, render: dateOnly },
            { title: 'What', dataIndex: 'kind', width: 150 },
            { title: 'Narration', dataIndex: 'narration' },
            { title: 'Amount', dataIndex: 'total', align: 'right', width: 140, render: (v: number) => <span className="money">{rupees(v)}</span> },
            { title: '', dataIndex: 'status', width: 110, render: (v: string) => (v === 'POSTED' ? null : <StatusPill tone="neutral">Reversed</StatusPill>) },
          ]} />
        </Card>
      )}

      <Alert type="info" showIcon style={{ marginBottom: 16 }}
        title={<>Stock is entered separately, by counting it: <Link to="/inventory/adjustments/new">new opening stock</Link>
          {s && Number(s.openingStockValue) > 0 && <> · already entered: {rupees(s.openingStockValue)}</>}</>}
        icon={<Boxes size={16} />} />

      {error && <Alert type="error" showIcon title={error} style={{ marginBottom: 16 }} closable onClose={() => setError(null)} />}

      <Card size="small" style={{ marginBottom: 16 }}>
        <Flex gap={12} wrap>
          <div><div style={{ fontSize: 12, marginBottom: 4 }}>Date (the day before you start selling)</div>
            <DatePicker value={date} allowClear={false} format="DD MMM YYYY" disabledDate={(d) => d.isAfter(dayjs(), 'day')}
              onChange={(d) => d && setDate(d)} /></div>
          <div style={{ flex: 1, minWidth: 240 }}><div style={{ fontSize: 12, marginBottom: 4 }}>Note (optional)</div>
            <Input value={note} maxLength={300} placeholder="e.g. Figures from the old register" onChange={(e) => setNote(e.target.value)} /></div>
        </Flex>
      </Card>

      <Row gutter={[16, 16]}>
        <Col xs={24} xl={12}>
          <Card size="small" title="Money and other accounts"
            extra={<Button size="small" icon={<Plus size={14} />} onClick={() => setAccLines((l) => [...l, { key: key() }])}>Add</Button>}>
            <Table<AccLine> rowKey="key" size="small" pagination={false} dataSource={accLines} columns={[
              { title: 'Account', key: 'a', render: (_, l) => (
                <Select showSearch optionFilterProp="label" value={l.accountId} style={{ width: '100%' }} placeholder="Account"
                  onChange={(v) => setAcc(l.key, { accountId: v })}
                  options={allowed.map((a) => ({ value: a.id, label: `${a.code} · ${a.name}` }))} />) },
              { title: 'Has (Dr)', key: 'd', width: 130, render: (_, l) => (
                <InputNumber min={0} precision={2} value={l.debit ?? undefined} style={{ width: '100%' }}
                  onChange={(v) => setAcc(l.key, { debit: v, credit: v ? null : l.credit })} />) },
              { title: 'Owes (Cr)', key: 'c', width: 130, render: (_, l) => (
                <InputNumber min={0} precision={2} value={l.credit ?? undefined} style={{ width: '100%' }}
                  onChange={(v) => setAcc(l.key, { credit: v, debit: v ? null : l.debit })} />) },
              { key: 'x', width: 40, render: (_, l) => (
                <Button type="text" size="small" icon={<Trash2 size={14} />} aria-label="Remove"
                  onClick={() => setAccLines((ls) => ls.filter((x) => x.key !== l.key))} />) },
            ]} />
            <Typography.Paragraph type="secondary" style={{ fontSize: 12, marginTop: 8, marginBottom: 0 }}>
              Cash in the drawer, bank balance, wallets, furniture (Has). Loans or the owner's capital (Owes). Leave the capital out
              and it comes out as the difference.
            </Typography.Paragraph>
          </Card>
        </Col>
        <Col xs={24} xl={12}>
          <PartyCard title="Suppliers: what you owe them" lines={supLines} setLines={setSupLines}
            options={(suppliers.data ?? []).map((x) => ({ value: x.id, label: x.name }))} />
          <div style={{ height: 16 }} />
          <CustomerCard lines={custLines} setLines={setCustLines} />
        </Col>
      </Row>

      <Card style={{ marginTop: 16 }}>
        <Flex justify="space-between" align="center" wrap gap={16}>
          <Flex gap={32} wrap>
            <Figure label="Shop has" value={has} />
            <Figure label="Shop owes" value={owes} />
            <Figure label="Owner's opening equity" value={equity} strong />
          </Flex>
          <Button type="primary" size="large" disabled={!ready} loading={post.isPending}
            onClick={() => modal.confirm({
              title: 'Post opening balances?',
              content: `Dated ${date.format('DD MMM YYYY')}. Owner's opening equity ${rupees(equity)}. A mistake is fixed by reversing the entry in the Journal.`,
              okText: 'Post', onOk: () => post.mutateAsync(),
            })}>
            Post opening balances
          </Button>
        </Flex>
      </Card>
    </>
  );
}

function Figure({ label, value, strong }: { label: string; value: number; strong?: boolean }) {
  return (
    <div>
      <div style={{ fontSize: 12, opacity: 0.7 }}>{label}</div>
      <div className="money" style={{ fontSize: strong ? 20 : 16, fontWeight: strong ? 700 : 500 }}>{rupees(value)}</div>
    </div>
  );
}

function PartyCard({ title, lines, setLines, options, onSearch, extra }: {
  title: string; lines: PartyLine[]; setLines: (f: (l: PartyLine[]) => PartyLine[]) => void;
  options: { value: number; label: string }[]; onSearch?: (q: string) => void; extra?: ReactNode;
}) {
  const set = (k: number, p: Partial<PartyLine>) => setLines((ls) => ls.map((l) => (l.key === k ? { ...l, ...p } : l)));
  const known = new Map(options.map((o) => [o.value, o.label]));
  return (
    <Card size="small" title={title} extra={<Flex gap={8}>{extra}
      <Button size="small" icon={<Plus size={14} />} onClick={() => setLines((l) => [...l, { key: key() }])}>Add</Button></Flex>}>
      <Table<PartyLine> rowKey="key" size="small" pagination={false} dataSource={lines} columns={[
        { title: 'Name', key: 'p', render: (_, l) => {
          const opts = l.partyId && !known.has(l.partyId) ? [...options, { value: l.partyId, label: l.label ?? '' }] : options;
          return (
            <Select showSearch value={l.partyId} style={{ width: '100%' }} placeholder="Search"
              filterOption={onSearch ? false : (input, o) => String(o?.label ?? '').toLowerCase().includes(input.toLowerCase())}
              onSearch={onSearch} options={opts}
              onChange={(v, o) => set(l.key, { partyId: v, label: (o as { label?: string })?.label })} />
          );
        } },
        { title: 'Amount', key: 'a', width: 150, render: (_, l) => (
          <InputNumber min={0} precision={2} value={l.amount ?? undefined} style={{ width: '100%' }}
            onChange={(v) => set(l.key, { amount: v })} />) },
        { key: 'x', width: 40, render: (_, l) => (
          <Button type="text" size="small" icon={<Trash2 size={14} />} aria-label="Remove"
            onClick={() => setLines((ls) => ls.filter((x) => x.key !== l.key))} />) },
      ]} />
    </Card>
  );
}

function CustomerCard({ lines, setLines }: { lines: PartyLine[]; setLines: (f: (l: PartyLine[]) => PartyLine[]) => void }) {
  const [q, setQ] = useState('');
  const term = useDebounced(q, 250);
  const found = useQuery({
    queryKey: ['customers', 'opening', term],
    queryFn: () => http.get<Page<Customer>>(`/customers?size=15&q=${encodeURIComponent(term)}`),
  });
  return (
    <PartyCard title="Customers: what they owe you" lines={lines} setLines={setLines} onSearch={setQ}
      options={(found.data?.items ?? []).map((c) => ({ value: c.id, label: c.phone ? `${c.name} · ${c.phone}` : c.name }))}
    />
  );
}
