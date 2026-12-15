import { useState } from 'react';
import { Alert, App, Button, DatePicker, Drawer, Flex, Form, Input, InputNumber, Select, Typography } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import dayjs, { type Dayjs } from 'dayjs';
import { http } from '@/lib/http';
import { errorMessage } from '@/lib/api-error';
import { rupees } from '@/lib/format';
import type { Account } from '../accounts/api';
import type { StockDoc, SupplierBalance } from './api';

export function SupplierPaymentDrawer({ supplierId, onClose }: { supplierId?: number; onClose: () => void }) {
  const { message } = App.useApp();
  const qc = useQueryClient();
  const [form] = Form.useForm<{ supplierId: number; date: Dayjs; amount: number; paidFromAccountId: number; reference?: string; notes?: string }>();
  const [error, setError] = useState<string | null>(null);
  const balances = useQuery({ queryKey: ['supplier-balances'], queryFn: () => http.get<SupplierBalance[]>('/suppliers/balances') });
  const accounts = useQuery({ queryKey: ['accounts'], queryFn: () => http.get<Account[]>('/accounting/accounts') });
  const selected = Form.useWatch('supplierId', form);
  const owed = balances.data?.find((b) => b.supplierId === selected)?.balance;
  const payFrom = (accounts.data ?? []).filter((a) => a.postable && a.active && a.type === 'ASSET'
    && !['ACCOUNTS_RECEIVABLE', 'INVENTORY', 'INVENTORY_TRANSIT', 'COD_RECEIVABLE', 'GATEWAY_RECEIVABLE', 'CARD_RECEIVABLE'].includes(a.systemKey ?? '')
    && !a.code.startsWith('12'));

  const pay = useMutation({
    mutationFn: (v: { supplierId: number; date: Dayjs; amount: number; paidFromAccountId: number; reference?: string; notes?: string }) =>
      http.post<StockDoc>('/inventory/supplier-payments', { ...v, date: v.date.format('YYYY-MM-DD') }),
    onSuccess: (d) => {
      message.success(`Paid — ${d.number}`);
      void qc.invalidateQueries({ queryKey: ['stock-docs'] });
      void qc.invalidateQueries({ queryKey: ['supplier-balances'] });
      onClose();
    },
    onError: (e) => setError(errorMessage(e)),
  });

  return (
    <Drawer open width={460} title="Pay a supplier" onClose={onClose} destroyOnHidden
      footer={<Flex justify="end" gap={8}><Button onClick={onClose}>Cancel</Button>
        <Button type="primary" loading={pay.isPending} onClick={() => form.submit()}>Record payment</Button></Flex>}>
      {error && <Alert type="error" showIcon title={error} style={{ marginBottom: 16 }} />}
      <Form form={form} layout="vertical" requiredMark={false}
        initialValues={{ supplierId, date: dayjs(), paidFromAccountId: payFrom.find((a) => a.systemKey === 'CASH')?.id }}
        onFinish={(v) => { setError(null); pay.mutate(v); }}>
        <Form.Item name="supplierId" label="Supplier" rules={[{ required: true, message: 'Required' }]}>
          <Select showSearch optionFilterProp="label"
            options={(balances.data ?? []).map((b) => ({ value: b.supplierId, label: b.name }))} />
        </Form.Item>
        {owed != null && (
          <Typography.Paragraph type="secondary" style={{ marginTop: -12 }}>
            {owed > 0 ? `You owe ${rupees(owed)}` : owed < 0 ? `Paid ${rupees(-owed)} in advance` : 'Nothing owed'}
          </Typography.Paragraph>
        )}
        <Form.Item name="date" label="Date" rules={[{ required: true }]}><DatePicker allowClear={false} style={{ width: '100%' }} /></Form.Item>
        <Form.Item name="amount" label="Amount (Rs)" rules={[{ required: true, message: 'Required' }]}>
          <InputNumber min={1} precision={2} style={{ width: '100%' }} />
        </Form.Item>
        <Form.Item name="paidFromAccountId" label="Paid from" rules={[{ required: true, message: 'Required' }]}>
          <Select options={payFrom.map((a) => ({ value: a.id, label: `${a.name} (${rupees(a.balance)})` }))} />
        </Form.Item>
        <Form.Item name="reference" label="Cheque / transfer no."><Input maxLength={80} /></Form.Item>
        <Form.Item name="notes" label="Notes"><Input.TextArea rows={2} maxLength={500} /></Form.Item>
      </Form>
    </Drawer>
  );
}
