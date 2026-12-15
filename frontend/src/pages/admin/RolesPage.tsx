import { useMemo, useState } from 'react';
import { Alert, App, Button, Checkbox, Drawer, Flex, Form, Input, Popconfirm, Table, Tag, Typography } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Plus } from 'lucide-react';
import { http } from '@/lib/http';
import { errorMessage, formErrors } from '@/lib/api-error';
import { useCan } from '@/auth/ability';
import { PageHeader } from '@/components/PageHeader';
import { MODULE_LABELS, type Permission, type Role } from './api';

type Editing = { mode: 'create' } | { mode: 'edit'; role: Role } | null;

export function RolesPage() {
  const [editing, setEditing] = useState<Editing>(null);
  const canWrite = useCan('auth.roles.write');
  const roles = useQuery({ queryKey: ['admin', 'roles'], queryFn: () => http.get<Role[]>('/admin/roles') });

  return (
    <>
      <PageHeader title="Roles & permissions" description="A role is a set of permissions. Give users roles, not single permissions."
        actions={canWrite && (
          <Button type="primary" icon={<Plus size={16} />} onClick={() => setEditing({ mode: 'create' })}>New role</Button>
        )} />
      <Table<Role>
        rowKey="id"
        loading={roles.isLoading}
        dataSource={roles.data ?? []}
        pagination={false}
        onRow={(r) => ({ onClick: () => setEditing({ mode: 'edit', role: r }), style: { cursor: 'pointer' } })}
        columns={[
          {
            title: 'Role', key: 'name', render: (_, r) => (
              <Flex align="center" gap={8}>
                <Typography.Text strong>{r.name}</Typography.Text>
                {r.system && <Tag>Built-in</Tag>}
              </Flex>
            ),
          },
          {
            title: 'Permissions', key: 'perms',
            render: (_, r) => (r.editable ? `${r.permissions.length}` : 'Everything'),
          },
          { title: 'Users', dataIndex: 'userCount' },
        ]}
      />
      {editing && <RoleDrawer editing={editing} onClose={() => setEditing(null)} />}
    </>
  );
}

function RoleDrawer({ editing, onClose }: { editing: NonNullable<Editing>; onClose: () => void }) {
  const { message } = App.useApp();
  const qc = useQueryClient();
  const [form] = Form.useForm<{ code?: string; name: string; permissions: string[] }>();
  const [error, setError] = useState<string | null>(null);
  const canWrite = useCan('auth.roles.write');
  const role = editing.mode === 'edit' ? editing.role : null;
  const locked = !!role && !role.editable;
  const readOnly = !canWrite || locked;

  const catalog = useQuery({ queryKey: ['admin', 'permissions'], queryFn: () => http.get<Permission[]>('/admin/permissions') });
  const grouped = useMemo(() => {
    const m = new Map<string, Permission[]>();
    (catalog.data ?? []).forEach((p) => m.set(p.module, [...(m.get(p.module) ?? []), p]));
    return [...m.entries()];
  }, [catalog.data]);

  const done = (text: string) => {
    message.success(text);
    void qc.invalidateQueries({ queryKey: ['admin', 'roles'] });
    onClose();
  };
  const fail = (err: unknown) => {
    const fields = formErrors(err);
    if (fields.length) form.setFields(fields as never);
    else setError(errorMessage(err));
  };

  const save = useMutation({
    mutationFn: (v: { code?: string; name: string; permissions: string[] }) =>
      role ? http.put(`/admin/roles/${role.id}`, { name: v.name, permissions: v.permissions })
        : http.post('/admin/roles', v),
    onSuccess: () => done(role ? 'Role saved. Users get the change within 15 minutes.' : 'Role created'),
    onError: fail,
  });
  const remove = useMutation({
    mutationFn: () => http.del(`/admin/roles/${role!.id}`),
    onSuccess: () => done('Role deleted'),
    onError: (e) => setError(errorMessage(e)),
  });

  return (
    <Drawer open width={640} onClose={onClose} destroyOnHidden title={role ? role.name : 'New role'}
      footer={!readOnly && (
        <Flex justify="space-between">
          <div>
            {role && !role.system && (
              <Popconfirm title="Delete this role?" onConfirm={() => remove.mutate()}>
                <Button danger loading={remove.isPending}>Delete</Button>
              </Popconfirm>
            )}
          </div>
          <Flex gap={8}>
            <Button onClick={onClose}>Cancel</Button>
            <Button type="primary" loading={save.isPending} onClick={() => form.submit()}>Save</Button>
          </Flex>
        </Flex>
      )}>
      {locked && <Alert type="info" showIcon style={{ marginBottom: 16 }} title="Admin always has every permission." />}
      {error && <Alert type="error" showIcon style={{ marginBottom: 16 }} title={error} />}
      <Form form={form} layout="vertical" requiredMark={false} disabled={readOnly}
        initialValues={role ? { name: role.name, permissions: role.permissions } : { permissions: [] }}
        onFinish={(v) => {
          setError(null);
          save.mutate(v);
        }}>
        {!role && (
          <Form.Item name="code" label="Code" extra="Capital letters and underscore, e.g. SENIOR_CASHIER"
            rules={[{ required: true, message: 'Required' }, { pattern: /^[A-Z][A-Z0-9_]{1,39}$/, message: 'Capital letters, digits, underscore' }]}>
            <Input />
          </Form.Item>
        )}
        <Form.Item name="name" label="Name" rules={[{ required: true, message: 'Required' }]}>
          <Input />
        </Form.Item>
        {!locked && (
          <Form.Item name="permissions" label="Permissions">
            <Checkbox.Group style={{ width: '100%' }}>
              <Flex vertical gap={16} style={{ width: '100%' }}>
                {grouped.map(([module, perms]) => (
                  <div key={module}>
                    <Typography.Text strong>{MODULE_LABELS[module] ?? module}</Typography.Text>
                    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(260px, 1fr))', gap: 6, marginTop: 6 }}>
                      {perms.map((p) => (
                        <Checkbox key={p.code} value={p.code}>{p.description}</Checkbox>
                      ))}
                    </div>
                  </div>
                ))}
              </Flex>
            </Checkbox.Group>
          </Form.Item>
        )}
      </Form>
    </Drawer>
  );
}
