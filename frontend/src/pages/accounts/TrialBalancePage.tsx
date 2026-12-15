import { useState } from 'react';
import { Alert, Button, DatePicker, Flex, Select, Table, Tag, Typography } from 'antd';
import { useQuery } from '@tanstack/react-query';
import dayjs, { type Dayjs } from 'dayjs';
import { Download } from 'lucide-react';
import { http } from '@/lib/http';
import { amount } from '@/lib/format';
import { downloadCsv } from '@/lib/csv';
import { PageHeader } from '@/components/PageHeader';
import type { Branch } from '../admin/api';
import { TYPE_LABEL, type Account } from './api';

type Row = { accountId: number; code: string; name: string; type: Account['type']; debit: number; credit: number };
type TrialBalance = { asOf: string; rows: Row[]; totalDebit: number; totalCredit: number; balanced: boolean };

export function TrialBalancePage() {
  const [asOf, setAsOf] = useState<Dayjs>(dayjs());
  const [branchId, setBranchId] = useState<number | ''>('');
  const branches = useQuery({ queryKey: ['branches'], queryFn: () => http.get<Branch[]>('/branches') });
  const tb = useQuery({
    queryKey: ['trial-balance', asOf.format('YYYY-MM-DD'), branchId],
    queryFn: () => http.get<TrialBalance>(`/accounting/reports/trial-balance?asOf=${asOf.format('YYYY-MM-DD')}${branchId ? `&branchId=${branchId}` : ''}`),
  });
  const t = tb.data;

  return (
    <>
      <PageHeader title="Trial balance" description="Every account's balance on one date. Total debits always equal total credits."
        actions={t && <Button icon={<Download size={16} />} onClick={() => downloadCsv(`trial-balance-${t.asOf}.csv`,
          ['Code', 'Account', 'Type', 'Debit', 'Credit'],
          [...t.rows.map((r) => [r.code, r.name, TYPE_LABEL[r.type], r.debit || '', r.credit || '']), ['', 'Total', '', t.totalDebit, t.totalCredit]])}>
          Export</Button>} />
      <Flex gap={8} wrap style={{ marginBottom: 16 }}>
        <DatePicker value={asOf} allowClear={false} onChange={(d) => d && setAsOf(d)} />
        {(branches.data?.length ?? 0) > 1 && (
          <Select value={branchId} style={{ width: 200 }} onChange={setBranchId}
            options={[{ value: '', label: 'All branches' }, ...(branches.data ?? []).map((b) => ({ value: b.id, label: b.name }))]} />
        )}
        {t && (t.balanced ? <Tag color="green" style={{ alignSelf: 'center' }}>Balanced</Tag> : <Tag color="red" style={{ alignSelf: 'center' }}>Not balanced</Tag>)}
      </Flex>
      {t && !t.balanced && <Alert type="error" showIcon style={{ marginBottom: 16 }} title="Debits and credits differ. Tell the system admin: this should never happen." />}
      <Table<Row> rowKey="accountId" size="middle" loading={tb.isLoading} dataSource={t?.rows ?? []} pagination={false}
        columns={[
          { title: 'Code', dataIndex: 'code', width: 110 },
          { title: 'Account', dataIndex: 'name' },
          { title: 'Type', dataIndex: 'type', width: 120, render: (v: Account['type']) => TYPE_LABEL[v] },
          { title: 'Debit (Rs)', dataIndex: 'debit', align: 'right', width: 170, render: (v: number) => <span className="money">{amount(v)}</span> },
          { title: 'Credit (Rs)', dataIndex: 'credit', align: 'right', width: 170, render: (v: number) => <span className="money">{amount(v)}</span> },
        ]}
        summary={() => t && (
          <Table.Summary.Row>
            <Table.Summary.Cell index={0} colSpan={3}><Typography.Text strong>Total</Typography.Text></Table.Summary.Cell>
            <Table.Summary.Cell index={3} align="right"><strong className="money">{amount(t.totalDebit, false)}</strong></Table.Summary.Cell>
            <Table.Summary.Cell index={4} align="right"><strong className="money">{amount(t.totalCredit, false)}</strong></Table.Summary.Cell>
          </Table.Summary.Row>
        )} />
    </>
  );
}
