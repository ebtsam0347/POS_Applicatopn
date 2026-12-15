import { Badge, Form, Input, InputNumber, Switch } from 'antd';
import { rupees } from '@/lib/format';
import { CrudPage } from '@/components/CrudPage';

type Customer = {
  id: number; name: string; phone: string | null; email: string | null; address: string | null;
  creditLimit: number; notes: string | null; active: boolean;
};

export function CustomersPage() {
  return (
    <CrudPage<Customer>
      title="Customers" description="Found at the till by phone number. A credit limit allows buying on account."
      path="/customers" queryKey="customers" noun="customer"
      readPermission="party.customers.read" writePermission="party.customers.write"
      defaults={{ creditLimit: 0 }}
      columns={[
        { title: 'Name', dataIndex: 'name' },
        { title: 'Phone', dataIndex: 'phone', render: (v: string | null) => v ?? '—' },
        { title: 'Credit limit', dataIndex: 'creditLimit', align: 'right', render: (v: number) => (v > 0 ? rupees(v) : '—') },
        { title: 'Status', dataIndex: 'active', render: (a: boolean) => <Badge status={a ? 'success' : 'default'} text={a ? 'Active' : 'Inactive'} /> },
      ]}
      fields={<>
        <Form.Item name="name" label="Name" rules={[{ required: true, message: 'Required' }]}><Input /></Form.Item>
        <Form.Item name="phone" label="Mobile" extra="e.g. 0300 1234567"><Input inputMode="tel" /></Form.Item>
        <Form.Item name="email" label="Email" rules={[{ type: 'email', message: 'Not a valid email' }]}><Input /></Form.Item>
        <Form.Item name="address" label="Address"><Input.TextArea rows={2} /></Form.Item>
        <Form.Item name="creditLimit" label="Credit limit (Rs)" extra="0 = cash only">
          <InputNumber min={0} style={{ width: 200 }} />
        </Form.Item>
        <Form.Item name="notes" label="Notes"><Input.TextArea rows={2} maxLength={500} /></Form.Item>
        <Form.Item name="active" label="Active" valuePropName="checked"><Switch /></Form.Item>
      </>}
    />
  );
}
