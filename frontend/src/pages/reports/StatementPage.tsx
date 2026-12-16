import { useState } from 'react';
import { Alert, Button, Card, DatePicker, Flex, Select, Tag, theme } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { Link } from '@tanstack/react-router';
import dayjs, { type Dayjs } from 'dayjs';
import { Download, Printer } from 'lucide-react';
import { http } from '@/lib/http';
import { amount, dateOnly } from '@/lib/format';
import { downloadCsv } from '@/lib/csv';
import { PageHeader } from '@/components/PageHeader';
import { RequestState } from '@/components/RequestState';
import type { Branch } from '../admin/api';
import { reportsApi, type Statement, type StatementLine } from './api';
import { defaultRange, iso, ReportRange, type Range } from './RangePicker';

/** Profit and loss (a date range) or balance sheet (one date), laid out like a printed statement. */
export function StatementPage({ kind }: { kind: 'pnl' | 'bs' }) {
  const [range, setRange] = useState<Range>(defaultRange);
  const [asOf, setAsOf] = useState<Dayjs>(dayjs());
  const [branchId, setBranchId] = useState<number | ''>('');
  const branches = useQuery({ queryKey: ['branches'], queryFn: () => http.get<Branch[]>('/branches') });
  const q = useQuery({
    queryKey: ['statement', kind, iso(range[0]), iso(range[1]), iso(asOf), branchId],
    queryFn: () => (kind === 'pnl'
      ? reportsApi.profitAndLoss(iso(range[0]), iso(range[1]), branchId)
      : reportsApi.balanceSheet(iso(asOf), branchId)),
  });
  const s = q.data;
  const pnl = kind === 'pnl';

  return (
    <>
      <PageHeader title={pnl ? 'Profit & loss' : 'Balance sheet'}
        description={pnl ? 'Sales less cost of goods and expenses, from the posted accounts.'
          : 'What the shop owns, what it owes, and the owner’s share, on one date.'}
        actions={s && (
          <Flex gap={8}>
            <Button icon={<Printer size={16} />} onClick={printStatement}>Print</Button>
            <Button icon={<Download size={16} />} onClick={() => exportStatement(s)}>Export</Button>
          </Flex>
        )} />
      <Flex gap={8} wrap style={{ marginBottom: 20 }} className="no-print">
        {pnl ? <ReportRange value={range} onChange={setRange} />
          : <DatePicker value={asOf} allowClear={false} format="DD MMM YYYY" onChange={(d) => d && setAsOf(d)} />}
        {(branches.data?.length ?? 0) > 1 && (
          <Select value={branchId} style={{ width: 200 }} onChange={setBranchId}
            options={[{ value: '', label: 'My branch' }, { value: 0, label: 'All branches' },
              ...(branches.data ?? []).map((b) => ({ value: b.id, label: b.name }))]} />
        )}
        {s && !pnl && (s.balanced ? <Tag color="green" style={{ alignSelf: 'center' }}>Balanced</Tag>
          : <Tag color="red" style={{ alignSelf: 'center' }}>Not balanced</Tag>)}
      </Flex>
      {s && !s.balanced && <Alert type="error" showIcon style={{ marginBottom: 16 }}
        title="Assets do not equal liabilities plus equity. Tell the system admin: this should never happen." />}
      <RequestState loading={q.isLoading} error={q.error} onRetry={() => q.refetch()}>
        {s && <StatementSheet s={s} />}
      </RequestState>
    </>
  );
}

function StatementSheet({ s }: { s: Statement }) {
  const { token } = theme.useToken();
  const pnl = s.kind === 'PROFIT_AND_LOSS';
  const result = (name: string) => s.results.find((r) => r.name === name);
  const row = (l: StatementLine, key: string, strong = false, indent = true) => (
    <div key={key} style={{ display: 'flex', justifyContent: 'space-between', padding: '6px 0', paddingLeft: indent ? 16 : 0,
      fontWeight: strong ? 600 : 400 }}>
      <span>
        {l.accountId
          ? <Link to="/accounts/ledger" search={{ accountId: l.accountId }} style={{ color: 'inherit' }}>
              <span style={{ color: token.colorTextTertiary, marginRight: 8 }}>{l.code}</span>{l.name}</Link>
          : l.name}
      </span>
      <span className="money" style={{ color: Number(l.amount) < 0 ? token.colorError : undefined }}>
        {Number(l.amount) < 0 ? `(${amount(-l.amount, false)})` : amount(l.amount, false)}
      </span>
    </div>
  );
  const total = (name: string, value: number, big = false) => (
    <div style={{ display: 'flex', justifyContent: 'space-between', padding: '10px 0', fontWeight: 700,
      fontSize: big ? 17 : 14, borderTop: `1px solid ${token.colorBorder}`, borderBottom: big ? `3px double ${token.colorBorder}` : undefined }}>
      <span>{name}</span>
      <span className="money" style={{ color: Number(value) < 0 ? token.colorError : undefined }}>
        {Number(value) < 0 ? `(${amount(-value, false)})` : amount(value, false)}
      </span>
    </div>
  );
  const section = (key: string) => {
    const sec = s.sections.find((x) => x.key === key);
    if (!sec) return null;
    return (
      <div key={key} style={{ marginBottom: 12 }}>
        <div style={{ fontSize: 12, textTransform: 'uppercase', letterSpacing: 0.6, color: token.colorTextSecondary, marginTop: 8 }}>
          {sec.title}
        </div>
        {sec.lines.length === 0 && <div style={{ padding: '6px 16px', color: token.colorTextTertiary }}>Nothing posted</div>}
        {sec.lines.map((l, i) => row(l, `${key}-${i}`))}
        {total(`Total ${sec.title.toLowerCase()}`, sec.total)}
      </div>
    );
  };

  return (
    <Card style={{ maxWidth: 760 }} className="statement-sheet">
      <div style={{ textAlign: 'center', marginBottom: 16 }}>
        <div style={{ fontSize: 18, fontWeight: 700 }}>{s.branchName}</div>
        <div style={{ color: token.colorTextSecondary }}>
          {pnl ? `Profit & loss · ${dateOnly(s.from)} to ${dateOnly(s.to)}` : `Balance sheet · as on ${dateOnly(s.to)}`}
        </div>
        <div style={{ color: token.colorTextTertiary, fontSize: 12 }}>Amounts in rupees; brackets are negative.</div>
      </div>
      {pnl ? (
        <>
          {section('revenue')}
          {section('cost')}
          {total('Gross profit', result('Gross profit')?.amount ?? 0)}
          {section('other')}
          {section('expenses')}
          {total(Number(result('Net profit')?.amount ?? 0) < 0 ? 'Net loss' : 'Net profit', result('Net profit')?.amount ?? 0, true)}
        </>
      ) : (
        <>
          {section('assets')}
          {total('Total assets', result('Total assets')?.amount ?? 0, true)}
          <div style={{ height: 16 }} />
          {section('liabilities')}
          {section('equity')}
          {total('Total liabilities and equity', result('Liabilities and equity')?.amount ?? 0, true)}
        </>
      )}
    </Card>
  );
}

function exportStatement(s: Statement) {
  const name = s.kind === 'PROFIT_AND_LOSS' ? `profit-and-loss-${s.from}-to-${s.to}` : `balance-sheet-${s.to}`;
  downloadCsv(`${name}.csv`, ['Section', 'Code', 'Account', 'Amount'], [
    ...s.sections.flatMap((sec) => [
      ...sec.lines.map((l) => [sec.title, l.code, l.name, l.amount]),
      [sec.title, '', `Total ${sec.title.toLowerCase()}`, sec.total],
    ]),
    ...s.results.map((r) => ['', '', r.name, r.amount]),
  ]);
}

/** Prints only the statement sheet (see pos.css). */
function printStatement() {
  document.body.dataset.print = 'statement';
  const done = () => { delete document.body.dataset.print; window.removeEventListener('afterprint', done); };
  window.addEventListener('afterprint', done);
  window.print();
}
