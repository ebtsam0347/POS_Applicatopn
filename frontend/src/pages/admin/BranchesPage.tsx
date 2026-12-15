import { useState } from 'react';
import { Alert, App, Badge, Button, Drawer, Flex, Form, Input, Switch, Table } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Plus } from 'lucide-react';
import { http } from '@/lib/http';
import { errorMessage, formErrors } from '@/lib/api-error';
import { PageHeader } from '@/components/PageHeader';
import type { Branch } from './api';

type Editing = { mode: 'create' } | { mode: 'edit'; branch: Branch } | null;

export function BranchesPage() {
  const [editing, setEditing] = useState<Editing>(null);
  const branches = useQuery({
    queryKey: ['branches', 'all'],
    queryFn: () => http.get<Branch[]>('/branches?includeInactive=true'),
  });
  return (
    <>
      <PageHeader title="Branches" description="Each shop of the business. Bills, stock and cash are kept per branch."
        actions={<Button type="primary" icon={<Plus size={16} />} onClick={() => setEditing({ mode: 'create' })}>Add branch</Button>} />
      <Table<Branch> rowKey="id" loading={branches.isLoading} dataSource={branches.data ?? []} pagination={false}
        onRow={(b) => ({ onClick: () => setEditing({ mode: 'edit', branch: b }), style: { cursor: 'pointer' } })}
        columns={[
          { title: 'Code', dataIndex: 'code', width: 120 },
          { title: 'Name', dataIndex: 'name' },
          { title: 'Phone', dataIndex: 'phone', render: (v: string | null) => v || '—' },
          { title: 'Status', dataIndex: 'active', render: (a: boolean) => <Badge status={a ? 'success' : 'default'} text={a ? 'Active' : 'Inactive'} /> },
        ]} />
      {editing && <BranchDrawer editing={editing} onClose={() => setEditing(null)} />}
    </>
  );
}

function BranchDrawer({ editing, onClose }: { editing: NonNullable<Editing>; onClose: () => void }) {
  const { message } = App.useApp();
  const qc = useQueryClient();
  const [form] = Form.useForm<Omit<Branch, 'id'>>();
  const [error, setError] = useState<string | null>(null);
  const branch = editing.mode === 'edit' ? editing.branch : null;

  const save = useMutation({
    mutationFn: (v: Omit<Branch, 'id'>) => branch ? http.put(`/branches/${branch.id}`, v) : http.post('/branches', v),
    onSuccess: () => {
      message.success('Saved');
      void qc.invalidateQueries({ queryKey: ['branches'] });
      onClose();
    },
    onError: (err) => {
      const fields = formErrors(err);
      if (fields.length) form.setFields(fields as never);
      else setError(errorMessage(err));
    },
  });

  return (
    <Drawer open width={480} onClose={onClose} destroyOnHidden title={branch ? branch.name : 'Add branch'}
      footer={<Flex justify="end" gap={8}><Button onClick={onClose}>Cancel</Button>
        <Button type="primary" loading={save.isPending} onClick={() => form.submit()}>Save</Button></Flex>}>
      {error && <Alert type="error" showIcon title={error} style={{ marginBottom: 16 }} />}
      <Form form={form} layout="vertical" requiredMark={false}
        initialValues={branch ?? { active: true }}
        onFinish={(v) => {
          setError(null);
          save.mutate({ ...v, code: branch ? branch.code : v.code });
        }}>
        <Form.Item name="code" label="Code" extra="Printed before bill numbers, e.g. GLB-000123. Can't change later."
          rules={[{ required: true, message: 'Required' }, { pattern: /^[A-Z0-9]{2,10}$/, message: '2–10 capital letters or digits' }]}>
          <Input disabled={!!branch} />
        </Form.Item>
        <Form.Item name="name" label="Name" rules={[{ required: true, message: 'Required' }]}><Input /></Form.Item>
        <Form.Item name="address" label="Address"><Input.TextArea rows={2} /></Form.Item>
        <Form.Item name="phone" label="Phone"><Input /></Form.Item>
        <Form.Item name="active" label="Active" valuePropName="checked"><Switch /></Form.Item>
      </Form>
    </Drawer>
  );
}
