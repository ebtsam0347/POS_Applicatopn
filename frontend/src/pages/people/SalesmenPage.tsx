import { Badge, Form, Input, InputNumber, Select, Switch } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { http } from '@/lib/http';
import { useAuth } from '@/auth/AuthProvider';
import { CrudPage } from '@/components/CrudPage';
import type { Branch } from '../admin/api';

type Salesman = { id: number; name: string; phone: string | null; branchId: number; commissionPercent: number; active: boolean };

export function SalesmenPage() {
  const { user } = useAuth();
  const branches = useQuery({ queryKey: ['branches'], queryFn: () => http.get<Branch[]>('/branches') });
  const branchName = (id: number) => branches.data?.find((b) => b.id === id)?.name ?? '—';
  return (
    <CrudPage<Salesman>
      title="Salesmen" description="Picked on each bill; their commission is worked out from their sales."
      path="/salesmen" queryKey="salesmen" noun="salesman" paged={false}
      readPermission="party.salesmen.read" writePermission="party.salesmen.write"
      defaults={{ commissionPercent: 0, branchId: user?.branch?.id }}
      columns={[
        { title: 'Name', dataIndex: 'name' },
        { title: 'Branch', dataIndex: 'branchId', render: (id: number) => branchName(id) },
        { title: 'Commission', dataIndex: 'commissionPercent', align: 'right', render: (v: number) => `${v}%` },
        { title: 'Status', dataIndex: 'active', render: (a: boolean) => <Badge status={a ? 'success' : 'default'} text={a ? 'Active' : 'Inactive'} /> },
      ]}
      fields={<>
        <Form.Item name="name" label="Name" rules={[{ required: true, message: 'Required' }]}><Input /></Form.Item>
        <Form.Item name="phone" label="Phone"><Input inputMode="tel" /></Form.Item>
        <Form.Item name="branchId" label="Branch" rules={[{ required: true, message: 'Required' }]}>
          <Select options={(branches.data ?? []).map((b) => ({ value: b.id, label: b.name }))} />
        </Form.Item>
        <Form.Item name="commissionPercent" label="Commission" rules={[{ required: true, message: 'Required' }]}>
          <InputNumber min={0} max={100} step={0.5} addonAfter="%" style={{ width: 160 }} />
        </Form.Item>
        <Form.Item name="active" label="Active" valuePropName="checked"><Switch /></Form.Item>
      </>}
    />
  );
}
