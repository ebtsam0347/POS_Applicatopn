import { useState } from 'react';
import {
  Alert, App, Badge, Button, Checkbox, Divider, Drawer, Flex, Form, Input, List, Popconfirm, Select, Switch,
  Table, Tag, Typography,
} from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Plus, Search } from 'lucide-react';
import { http } from '@/lib/http';
import { errorMessage, formErrors } from '@/lib/api-error';
import { dateTime, device } from '@/lib/format';
import { useAuth } from '@/auth/AuthProvider';
import { useCan } from '@/auth/ability';
import { PageHeader } from '@/components/PageHeader';
import type { Branch, Page, Role, SessionRow, UserRow } from './api';

type Editing = { mode: 'create' } | { mode: 'edit'; user: UserRow } | null;

export function UsersPage() {
  const [q, setQ] = useState('');
  const [editing, setEditing] = useState<Editing>(null);
  const canWrite = useCan('auth.users.write');
  const canAssign = useCan('auth.roles.assign');

  const users = useQuery({
    queryKey: ['admin', 'users', q],
    queryFn: () => http.get<Page<UserRow>>(`/admin/users?size=200&q=${encodeURIComponent(q)}`),
  });

  return (
    <>
      <PageHeader title="Users" description="Staff who can sign in, their roles and branches."
        actions={canWrite && canAssign && (
          <Button type="primary" icon={<Plus size={16} />} onClick={() => setEditing({ mode: 'create' })}>
            Add user
          </Button>
        )} />
      <Flex style={{ marginBottom: 16 }}>
        <Input allowClear prefix={<Search size={16} />} placeholder="Search by name or username"
          style={{ maxWidth: 320 }} onChange={(e) => setQ(e.target.value)} />
      </Flex>
      <Table<UserRow>
        rowKey="id"
        loading={users.isLoading}
        dataSource={users.data?.items ?? []}
        pagination={{ pageSize: 25, hideOnSinglePage: true }}
        onRow={(u) => ({ onClick: () => setEditing({ mode: 'edit', user: u }), style: { cursor: 'pointer' } })}
        scroll={{ x: 760 }}
        columns={[
          {
            title: 'Name', key: 'name', render: (_, u) => (
              <div>
                <Typography.Text strong>{u.fullName}</Typography.Text>
                <Typography.Text type="secondary" style={{ display: 'block', fontSize: 13 }}>{u.username}</Typography.Text>
              </div>
            ),
          },
          { title: 'Roles', key: 'roles', render: (_, u) => u.roles.map((r) => <Tag key={r.id}>{r.name}</Tag>) },
          {
            title: 'Status', key: 'status', render: (_, u) => !u.enabled ? <Badge status="default" text="Disabled" />
              : u.locked ? <Badge status="error" text="Locked" />
              : u.mustChangePassword ? <Badge status="warning" text="Temporary password" />
              : <Badge status="success" text="Active" />,
          },
          { title: 'Last sign-in', dataIndex: 'lastLoginAt', render: (v: string | null) => (v ? dateTime(v) : 'Never') },
        ]}
      />
      {editing && <UserDrawer editing={editing} onClose={() => setEditing(null)} />}
    </>
  );
}

type FormValues = {
  username?: string;
  fullName: string;
  temporaryPassword?: string;
  roleIds: number[];
  branchIds: number[];
  defaultBranchId?: number;
  enabled?: boolean;
};

function UserDrawer({ editing, onClose }: { editing: NonNullable<Editing>; onClose: () => void }) {
  const { message } = App.useApp();
  const qc = useQueryClient();
  const { user: me } = useAuth();
  const [form] = Form.useForm<FormValues>();
  const [error, setError] = useState<string | null>(null);
  const canWrite = useCan('auth.users.write');
  const canAssign = useCan('auth.roles.assign');
  const canSessions = useCan('auth.sessions.manage');
  const isCreate = editing.mode === 'create';
  const user = editing.mode === 'edit' ? editing.user : null;
  const isSelf = user?.id === me?.id;

  const roles = useQuery({ queryKey: ['admin', 'roles'], queryFn: () => http.get<Role[]>('/admin/roles') });
  const branches = useQuery({
    queryKey: ['branches', 'all'],
    queryFn: () => http.get<Branch[]>('/branches?includeInactive=true'),
  });
  const branchIds = Form.useWatch('branchIds', form) ?? [];

  const refresh = () => void qc.invalidateQueries({ queryKey: ['admin', 'users'] });
  const fail = (err: unknown) => {
    const fields = formErrors(err);
    if (fields.length) form.setFields(fields as never);
    else setError(errorMessage(err));
  };

  const save = useMutation({
    mutationFn: async (v: FormValues) => {
      if (isCreate) return http.post<UserRow>('/admin/users', v);
      const updated = await http.put<UserRow>(`/admin/users/${user!.id}`, {
        fullName: v.fullName, branchIds: v.branchIds, defaultBranchId: v.defaultBranchId, enabled: v.enabled,
      });
      const before = [...user!.roles.map((r) => r.id)].sort().join(',');
      const after = [...v.roleIds].sort().join(',');
      if (canAssign && !isSelf && before !== after) {
        return http.put<UserRow>(`/admin/users/${user!.id}/roles`, { roleIds: v.roleIds });
      }
      return updated;
    },
    onSuccess: () => {
      message.success(isCreate ? 'User added. Give them the temporary password.' : 'Saved');
      refresh();
      onClose();
    },
    onError: fail,
  });

  const reset = useMutation({
    mutationFn: (temporaryPassword: string) =>
      http.post(`/admin/users/${user!.id}/reset-password`, { temporaryPassword }),
    onSuccess: () => {
      message.success('Temporary password set. They must change it at next sign-in.');
      refresh();
    },
    onError: (e) => message.error(errorMessage(e)),
  });

  const unlock = useMutation({
    mutationFn: () => http.post(`/admin/users/${user!.id}/unlock`),
    onSuccess: () => {
      message.success('Unlocked');
      refresh();
    },
    onError: (e) => message.error(errorMessage(e)),
  });

  const sessions = useQuery({
    queryKey: ['admin', 'users', user?.id, 'sessions'],
    queryFn: () => http.get<SessionRow[]>(`/admin/users/${user!.id}/sessions`),
    enabled: !!user && canSessions,
  });
  const signOutAll = useMutation({
    mutationFn: () => http.del(`/admin/users/${user!.id}/sessions`),
    onSuccess: () => {
      message.success('Signed out of every device');
      void sessions.refetch();
    },
    onError: (e) => message.error(errorMessage(e)),
  });

  const [tempPassword, setTempPassword] = useState('');

  return (
    <Drawer open width={520} onClose={onClose} title={isCreate ? 'Add user' : user!.fullName} destroyOnHidden
      footer={canWrite && (
        <Flex justify="end" gap={8}>
          <Button onClick={onClose}>Cancel</Button>
          <Button type="primary" loading={save.isPending} onClick={() => form.submit()}>
            {isCreate ? 'Add user' : 'Save'}
          </Button>
        </Flex>
      )}>
      {error && <Alert type="error" title={error} showIcon style={{ marginBottom: 16 }} />}
      <Form<FormValues> form={form} layout="vertical" requiredMark={false} disabled={!canWrite}
        onFinish={(v) => {
          setError(null);
          save.mutate(v);
        }}
        initialValues={user ? {
          fullName: user.fullName, roleIds: user.roles.map((r) => r.id), branchIds: user.branchIds,
          defaultBranchId: user.defaultBranchId ?? undefined, enabled: user.enabled,
        } : { roleIds: [], branchIds: [] }}>
        {isCreate && (
          <Form.Item name="username" label="Username" extra="Lowercase, e.g. ali.raza"
            rules={[{ required: true, message: 'Required' }, { pattern: /^[a-z0-9._-]{3,60}$/, message: '3–60 lowercase letters, digits, . _ -' }]}>
            <Input autoComplete="off" />
          </Form.Item>
        )}
        <Form.Item name="fullName" label="Full name" rules={[{ required: true, message: 'Required' }]}>
          <Input />
        </Form.Item>
        {isCreate && (
          <Form.Item name="temporaryPassword" label="Temporary password"
            extra="At least 8 characters with letters and numbers. They change it at first sign-in."
            rules={[{ required: true, message: 'Required' }, { min: 8, message: 'At least 8 characters' }]}>
            <Input.Password autoComplete="new-password" />
          </Form.Item>
        )}
        <Form.Item name="roleIds" label="Roles" rules={[{ required: true, message: 'Pick at least one role' }]}
          extra={isSelf ? "You can't change your own roles." : undefined}>
          <Checkbox.Group disabled={!canAssign || isSelf} style={{ display: 'grid', gap: 8 }}
            options={(roles.data ?? []).map((r) => ({ value: r.id, label: r.name }))} />
        </Form.Item>
        <Form.Item name="branchIds" label="Branches" extra="Roles that see all branches can work in any branch.">
          <Select mode="multiple" placeholder="Pick branches"
            options={(branches.data ?? []).map((b) => ({ value: b.id, label: b.active ? b.name : `${b.name} (inactive)` }))} />
        </Form.Item>
        <Form.Item name="defaultBranchId" label="Default branch">
          <Select allowClear placeholder="Branch used at sign-in"
            options={(branches.data ?? []).filter((b) => branchIds.includes(b.id)).map((b) => ({ value: b.id, label: b.name }))} />
        </Form.Item>
        {!isCreate && (
          <Form.Item name="enabled" label="Can sign in" valuePropName="checked"
            extra={isSelf ? "You can't disable your own account." : 'Turning this off signs them out everywhere.'}>
            <Switch disabled={isSelf} />
          </Form.Item>
        )}
      </Form>

      {user && canWrite && (
        <>
          <Divider />
          <Typography.Title level={5}>Password</Typography.Title>
          {user.locked && (
            <Alert type="warning" showIcon style={{ marginBottom: 12 }}
              title="Locked after too many wrong passwords"
              action={<Button size="small" loading={unlock.isPending} onClick={() => unlock.mutate()}>Unlock</Button>} />
          )}
          <Flex gap={8}>
            <Input.Password placeholder="New temporary password" value={tempPassword} autoComplete="new-password"
              onChange={(e) => setTempPassword(e.target.value)} />
            <Popconfirm title="Set this temporary password?" description="They are signed out and must change it."
              onConfirm={() => reset.mutate(tempPassword)} disabled={tempPassword.length < 8}>
              <Button disabled={tempPassword.length < 8} loading={reset.isPending}>Reset</Button>
            </Popconfirm>
          </Flex>
        </>
      )}

      {user && canSessions && (
        <>
          <Divider />
          <Flex justify="space-between" align="center">
            <Typography.Title level={5} style={{ margin: 0 }}>Signed-in devices</Typography.Title>
            {(sessions.data?.length ?? 0) > 0 && (
              <Popconfirm title="Sign out of every device?" onConfirm={() => signOutAll.mutate()}>
                <Button size="small" danger>Sign out all</Button>
              </Popconfirm>
            )}
          </Flex>
          <List size="small" loading={sessions.isLoading} dataSource={sessions.data ?? []}
            locale={{ emptyText: 'Not signed in anywhere' }}
            renderItem={(s) => (
              <List.Item>
                <List.Item.Meta title={device(s.userAgent)}
                  description={`Last used ${dateTime(s.lastUsedAt)}${s.ipAddress ? ` · ${s.ipAddress}` : ''}`} />
              </List.Item>
            )} />
        </>
      )}
    </Drawer>
  );
}
