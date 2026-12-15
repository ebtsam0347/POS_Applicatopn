import { useMemo, useState } from 'react';
import { Alert, App, Button, Drawer, Flex, Form, Input, Switch, Table, Tag, Typography } from 'antd';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useNavigate } from '@tanstack/react-router';
import { Plus } from 'lucide-react';
import { http } from '@/lib/http';
import { errorMessage, formErrors } from '@/lib/api-error';
import { amount } from '@/lib/format';
import { useCan } from '@/auth/ability';
import { PageHeader } from '@/components/PageHeader';
import { useAccounts } from './AccountSelect';
import { TYPE_LABEL, type Account } from './api';

type Node = Account & { children?: Node[] };

function buildTree(list: Account[]): Node[] {
  const byId = new Map<number, Node>(list.map((a) => [a.id, { ...a }]));
  const roots: Node[] = [];
  byId.forEach((n) => {
    const parent = n.parentId != null ? byId.get(n.parentId) : undefined;
    if (parent) (parent.children ??= []).push(n);
    else roots.push(n);
  });
  return roots;
}

export function ChartOfAccountsPage() {
  const accounts = useAccounts();
  const canWrite = useCan('accounting.accounts.write');
  const navigate = useNavigate();
  const [editing, setEditing] = useState<{ account?: Account; parent?: Account } | null>(null);
  const tree = useMemo(() => buildTree(accounts.data ?? []), [accounts.data]);
  const allKeys = useMemo(() => (accounts.data ?? []).filter((a) => !a.postable).map((a) => a.id), [accounts.data]);

  return (
    <>
      <PageHeader title="Chart of accounts" description="Balances as of today. Group accounts show the total of the accounts under them." />
      <Table<Node>
        rowKey="id"
        size="middle"
        loading={accounts.isLoading}
        dataSource={tree}
        pagination={false}
        expandable={{ expandedRowKeys: allKeys, showExpandColumn: true }}
        scroll={{ x: 760 }}
        columns={[
          { title: 'Code', dataIndex: 'code', width: 150 },
          {
            title: 'Account', key: 'name', render: (_, a) => (
              <Flex align="center" gap={8}>
                <Typography.Text strong={!a.postable} type={a.active ? undefined : 'secondary'}>{a.name}</Typography.Text>
                {a.systemKey && <Tag>Used by postings</Tag>}
                {!a.active && <Tag>Off</Tag>}
              </Flex>
            ),
          },
          { title: 'Type', dataIndex: 'type', width: 110, render: (t: Account['type']) => TYPE_LABEL[t] },
          {
            title: 'Balance (Rs)', dataIndex: 'balance', align: 'right', width: 170,
            render: (v: number, a) => (
              <span className="money" style={{ fontWeight: a.postable ? 400 : 600, color: v < 0 ? '#B42318' : undefined }}>
                {amount(v) || '—'}
              </span>
            ),
          },
          {
            key: 'actions', width: 210, align: 'right', render: (_, a) => (
              <Flex gap={4} justify="end" onClick={(e) => e.stopPropagation()}>
                {a.postable && (
                  <Button size="small" type="link" onClick={() => void navigate({ to: '/accounts/ledger', search: { accountId: a.id } })}>
                    Ledger
                  </Button>
                )}
                {canWrite && !a.postable && (
                  <Button size="small" type="link" icon={<Plus size={14} />} onClick={() => setEditing({ parent: a })}>Add</Button>
                )}
                {canWrite && <Button size="small" type="link" onClick={() => setEditing({ account: a })}>Edit</Button>}
              </Flex>
            ),
          },
        ]}
      />
      {editing && <AccountDrawer {...editing} onClose={() => setEditing(null)} />}
    </>
  );
}

function AccountDrawer({ account, parent, onClose }: { account?: Account; parent?: Account; onClose: () => void }) {
  const { message } = App.useApp();
  const qc = useQueryClient();
  const [form] = Form.useForm();
  const [error, setError] = useState<string | null>(null);
  const save = useMutation({
    mutationFn: (v: Record<string, unknown>) => account
      ? http.put(`/accounting/accounts/${account.id}`, { name: v.name, active: v.active })
      : http.post('/accounting/accounts', { ...v, parentId: parent!.id }),
    onSuccess: () => {
      message.success('Saved');
      void qc.invalidateQueries({ queryKey: ['accounts'] });
      onClose();
    },
    onError: (err) => {
      const f = formErrors(err);
      if (f.length) form.setFields(f as never);
      else setError(errorMessage(err));
    },
  });
  return (
    <Drawer open width={440} destroyOnHidden onClose={onClose}
      title={account ? `${account.code} · ${account.name}` : `New account under ${parent!.name}`}
      footer={<Flex justify="end" gap={8}><Button onClick={onClose}>Cancel</Button>
        <Button type="primary" loading={save.isPending} onClick={() => form.submit()}>Save</Button></Flex>}>
      {error && <Alert type="error" showIcon title={error} style={{ marginBottom: 16 }} />}
      <Form form={form} layout="vertical" requiredMark={false}
        initialValues={account ? { name: account.name, active: account.active } : { postable: true }}
        onFinish={(v) => { setError(null); save.mutate(v); }}>
        {!account && (
          <Form.Item name="code" label="Code" extra={`Next to ${parent!.code}, e.g. ${parent!.code.slice(0, 2)}50`}
            rules={[{ required: true, message: 'Required' }, { pattern: /^[0-9]{4,10}$/, message: '4 to 10 digits' }]}>
            <Input />
          </Form.Item>
        )}
        <Form.Item name="name" label="Name" rules={[{ required: true, message: 'Required' }]}><Input /></Form.Item>
        {!account && (
          <Form.Item name="postable" label="Takes entries" valuePropName="checked"
            extra="Off makes a group that only holds other accounts.">
            <Switch />
          </Form.Item>
        )}
        {account && (
          <Form.Item name="active" label="In use" valuePropName="checked"
            extra={account.systemKey ? 'Automatic postings use this account, so it stays on.' : undefined}>
            <Switch disabled={!!account.systemKey} />
          </Form.Item>
        )}
      </Form>
    </Drawer>
  );
}
