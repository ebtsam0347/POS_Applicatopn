import { App, Switch, Table } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { http } from '@/lib/http';
import { errorMessage } from '@/lib/api-error';
import { useCan } from '@/auth/ability';
import { PageHeader } from '@/components/PageHeader';
import { AccountSelect } from './AccountSelect';
import type { PaymentMethod } from './api';

export function PaymentMethodsPage() {
  const { message } = App.useApp();
  const qc = useQueryClient();
  const canWrite = useCan('accounting.accounts.write');
  const methods = useQuery({ queryKey: ['payment-methods'], queryFn: () => http.get<PaymentMethod[]>('/accounting/payment-methods') });
  const save = useMutation({
    mutationFn: (m: PaymentMethod) => http.put(`/accounting/payment-methods/${m.id}`,
      { name: m.name, accountId: m.accountId, sortOrder: m.sortOrder, active: m.active }),
    onSuccess: () => { message.success('Saved'); void qc.invalidateQueries({ queryKey: ['payment-methods'] }); },
    onError: (e) => { message.error(errorMessage(e)); void qc.invalidateQueries({ queryKey: ['payment-methods'] }); },
  });
  return (
    <>
      <PageHeader title="Payment methods" description="Where money from each way of paying is recorded. The till shows the ones switched on." />
      <Table<PaymentMethod> rowKey="id" loading={methods.isLoading} dataSource={methods.data ?? []} pagination={false}
        columns={[
          { title: 'Method', dataIndex: 'name' },
          {
            title: 'Goes to account', key: 'a', width: 380, render: (_, m) => canWrite
              ? <AccountSelect value={m.accountId} onChange={(v) => save.mutate({ ...m, accountId: v })} />
              : m.accountName,
          },
          {
            title: 'On', dataIndex: 'active', width: 80, render: (_, m) => (
              <Switch checked={m.active} disabled={!canWrite || m.code === 'CASH'} onChange={(v) => save.mutate({ ...m, active: v })} />
            ),
          },
        ]} />
    </>
  );
}
