import { useState } from 'react';
import { Button, Card, DatePicker, Empty, Flex, Statistic, Table } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { useNavigate, useSearch } from '@tanstack/react-router';
import dayjs, { type Dayjs } from 'dayjs';
import { Download } from 'lucide-react';
import { http } from '@/lib/http';
import { amount, dateOnly } from '@/lib/format';
import { downloadCsv } from '@/lib/csv';
import { PageHeader } from '@/components/PageHeader';
import { AccountSelect } from './AccountSelect';
import { SOURCE_LABEL } from './api';

type LedgerRow = {
  entryId: number; entryNo: string; date: string; sourceType: string; reference: string | null; narration: string;
  memo: string | null; debit: number; credit: number; balance: number;
};
type Ledger = {
  accountId: number; code: string; name: string; normalSide: string; from: string; to: string; openingBalance: number;
  totalDebit: number; totalCredit: number; closingBalance: number; rows: LedgerRow[];
};

export function LedgerPage() {
  const search = useSearch({ from: '/app/accounts/ledger' });
  const navigate = useNavigate();
  const [range, setRange] = useState<[Dayjs, Dayjs]>([dayjs().startOf('month'), dayjs()]);
  const accountId = search.accountId;

  const ledger = useQuery({
    queryKey: ['ledger', accountId, range[0].format('YYYY-MM-DD'), range[1].format('YYYY-MM-DD')],
    enabled: !!accountId,
    queryFn: () => http.get<Ledger>(`/accounting/reports/ledger/${accountId}?from=${range[0].format('YYYY-MM-DD')}&to=${range[1].format('YYYY-MM-DD')}`),
  });
  const l = ledger.data;

  const exportCsv = () => l && downloadCsv(`ledger-${l.code}-${l.from}-${l.to}.csv`,
    ['Date', 'Entry', 'Kind', 'Narration', 'Reference', 'Debit', 'Credit', 'Balance'],
    [['', '', '', 'Opening balance', '', '', '', l.openingBalance],
      ...l.rows.map((r) => [r.date, r.entryNo, SOURCE_LABEL[r.sourceType] ?? r.sourceType, r.memo ? `${r.narration} — ${r.memo}` : r.narration,
        r.reference ?? '', r.debit || '', r.credit || '', r.balance])]);

  return (
    <>
      <PageHeader title="Ledger" description="Every line posted to one account, with the running balance."
        actions={l && <Button icon={<Download size={16} />} onClick={exportCsv}>Export</Button>} />
      <Flex gap={8} wrap style={{ marginBottom: 16 }}>
        <AccountSelect value={accountId} style={{ width: 340 }} placeholder="Choose an account"
          onChange={(v) => void navigate({ to: '/accounts/ledger', search: { accountId: v } })} />
        <DatePicker.RangePicker value={range} allowClear={false} onChange={(v) => v?.[0] && v[1] && setRange([v[0], v[1]])} />
      </Flex>
      {!accountId ? <Card><Empty description="Choose an account to see its ledger" /></Card> : (
        <>
          {l && (
            <Flex gap={16} wrap style={{ marginBottom: 16 }}>
              {[['Opening', l.openingBalance], ['Debits', l.totalDebit], ['Credits', l.totalCredit], ['Closing', l.closingBalance]].map(([t, v]) => (
                <Card key={t as string} size="small" style={{ minWidth: 180 }}>
                  <Statistic title={t as string} value={amount(v as number, false)} prefix="Rs" />
                </Card>
              ))}
            </Flex>
          )}
          <Table<LedgerRow> rowKey={(r) => `${r.entryId}-${r.memo}-${r.debit}-${r.credit}`} size="middle" loading={ledger.isLoading}
            dataSource={l?.rows ?? []} pagination={{ pageSize: 100, hideOnSinglePage: true }} scroll={{ x: 860 }}
            columns={[
              { title: 'Date', dataIndex: 'date', width: 120, render: (d: string) => dateOnly(d) },
              { title: 'Entry', dataIndex: 'entryNo', width: 110 },
              { title: 'Narration', key: 'n', render: (_, r) => (r.memo ? `${r.narration} — ${r.memo}` : r.narration) },
              { title: 'Debit', dataIndex: 'debit', align: 'right', width: 130, render: (v: number) => <span className="money">{amount(v)}</span> },
              { title: 'Credit', dataIndex: 'credit', align: 'right', width: 130, render: (v: number) => <span className="money">{amount(v)}</span> },
              { title: 'Balance', dataIndex: 'balance', align: 'right', width: 150, render: (v: number) => <span className="money" style={{ color: v < 0 ? '#B42318' : undefined }}>{amount(v, false)}</span> },
            ]} />
        </>
      )}
    </>
  );
}
