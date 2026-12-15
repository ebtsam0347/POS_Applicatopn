import { Badge, Form, Input, Switch } from 'antd';
import { CrudPage } from '@/components/CrudPage';
import type { Category } from './api';

export function CategoriesPage() {
  return (
    <CrudPage<Category>
      title="Categories" description="Groups for products and reports, e.g. Jackets, Jeans."
      path="/catalog/categories" queryKey="categories" noun="category" paged={false}
      readPermission="catalog.products.read" writePermission="catalog.products.write"
      columns={[
        { title: 'Name', dataIndex: 'name' },
        { title: 'Status', dataIndex: 'active', render: (a: boolean) => <Badge status={a ? 'success' : 'default'} text={a ? 'In use' : 'Hidden'} /> },
      ]}
      fields={<>
        <Form.Item name="name" label="Name" rules={[{ required: true, message: 'Required' }]}><Input /></Form.Item>
        <Form.Item name="active" label="In use" valuePropName="checked"><Switch /></Form.Item>
      </>}
    />
  );
}
