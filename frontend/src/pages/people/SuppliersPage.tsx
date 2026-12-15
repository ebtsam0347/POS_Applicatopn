import { Badge, Form, Input, InputNumber, Switch } from 'antd';
import { CrudPage } from '@/components/CrudPage';

type Supplier = {
  id: number; name: string; contactPerson: string | null; phone: string | null; email: string | null;
  address: string | null; ntn: string | null; paymentTermsDays: number; notes: string | null; active: boolean;
};

export function SuppliersPage() {
  return (
    <CrudPage<Supplier>
      title="Suppliers" description="Who you buy stock from, and how many days you get to pay."
      path="/suppliers" queryKey="suppliers" noun="supplier"
      readPermission="party.suppliers.read" writePermission="party.suppliers.write"
      defaults={{ paymentTermsDays: 0 }}
      columns={[
        { title: 'Name', dataIndex: 'name' },
        { title: 'Contact', dataIndex: 'contactPerson', render: (v: string | null) => v ?? '—' },
        { title: 'Phone', dataIndex: 'phone', render: (v: string | null) => v ?? '—' },
        { title: 'Pays in', dataIndex: 'paymentTermsDays', render: (d: number) => (d ? `${d} days` : 'Cash') },
        { title: 'Status', dataIndex: 'active', render: (a: boolean) => <Badge status={a ? 'success' : 'default'} text={a ? 'Active' : 'Inactive'} /> },
      ]}
      fields={<>
        <Form.Item name="name" label="Name" rules={[{ required: true, message: 'Required' }]}><Input /></Form.Item>
        <Form.Item name="contactPerson" label="Contact person"><Input /></Form.Item>
        <Form.Item name="phone" label="Phone"><Input inputMode="tel" /></Form.Item>
        <Form.Item name="email" label="Email" rules={[{ type: 'email', message: 'Not a valid email' }]}><Input /></Form.Item>
        <Form.Item name="address" label="Address"><Input.TextArea rows={2} /></Form.Item>
        <Form.Item name="ntn" label="NTN"><Input /></Form.Item>
        <Form.Item name="paymentTermsDays" label="Payment terms (days)" extra="0 = pay on delivery">
          <InputNumber min={0} max={365} style={{ width: 160 }} />
        </Form.Item>
        <Form.Item name="notes" label="Notes"><Input.TextArea rows={2} maxLength={500} /></Form.Item>
        <Form.Item name="active" label="Active" valuePropName="checked"><Switch /></Form.Item>
      </>}
    />
  );
}
