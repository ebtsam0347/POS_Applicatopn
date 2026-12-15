import { useState, type ReactNode } from 'react';
import { Alert, App, Button, Drawer, Flex, Form, Input, Table, type TableColumnsType } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Plus, Search } from 'lucide-react';
import { http } from '@/lib/http';
import { errorMessage, formErrors } from '@/lib/api-error';
import { useDebounced } from '@/lib/use-debounced';
import { useCan } from '@/auth/ability';
import { PageHeader } from './PageHeader';

type Row = { id: number; name: string };

/**
 * List + drawer form for simple records (customers, suppliers, salesmen,
 * categories): one table, one search box, one form for add and edit.
 */
export function CrudPage<T extends Row>({
  title, description, path, queryKey, readPermission, writePermission, columns, fields, toForm, defaults, paged = true,
  searchable = true, noun,
}: {
  title: string;
  description?: string;
  path: string;
  queryKey: string;
  readPermission: string;
  writePermission: string;
  columns: TableColumnsType<T>;
  fields: ReactNode;
  toForm?: (row: T) => Record<string, unknown>;
  defaults?: Record<string, unknown>;
  paged?: boolean;
  searchable?: boolean;
  noun: string;
}) {
  const [q, setQ] = useState('');
  const [editing, setEditing] = useState<T | 'new' | null>(null);
  const term = useDebounced(q);
  const canRead = useCan(readPermission);
  const canWrite = useCan(writePermission);

  const list = useQuery({
    queryKey: [queryKey, term],
    enabled: canRead,
    queryFn: async () => {
      if (!paged) return http.get<T[]>(path);
      const page = await http.get<{ items: T[] }>(`${path}?size=200&q=${encodeURIComponent(term)}`);
      return page.items;
    },
  });

  const rows = (list.data ?? []).filter((r) => paged || !term || r.name.toLowerCase().includes(term.toLowerCase()));

  return (
    <>
      <PageHeader title={title} description={description}
        actions={canWrite && <Button type="primary" icon={<Plus size={16} />} onClick={() => setEditing('new')}>Add {noun}</Button>} />
      {searchable && (
        <Flex style={{ marginBottom: 16 }}>
          <Input allowClear prefix={<Search size={16} />} placeholder="Search" style={{ maxWidth: 320 }}
            onChange={(e) => setQ(e.target.value)} />
        </Flex>
      )}
      <Table<T> rowKey="id" loading={list.isLoading} dataSource={rows} columns={columns} scroll={{ x: 640 }}
        pagination={{ pageSize: 25, hideOnSinglePage: true }}
        onRow={(r) => ({ onClick: () => setEditing(r), style: { cursor: 'pointer' } })} />
      {editing && (
        <EditDrawer<T> row={editing === 'new' ? null : editing} path={path} queryKey={queryKey} noun={noun}
          readOnly={!canWrite} fields={fields} toForm={toForm} defaults={defaults} onClose={() => setEditing(null)} />
      )}
    </>
  );
}

function EditDrawer<T extends Row>({ row, path, queryKey, noun, readOnly, fields, toForm, defaults, onClose }: {
  row: T | null; path: string; queryKey: string; noun: string; readOnly: boolean; fields: ReactNode;
  toForm?: (row: T) => Record<string, unknown>; defaults?: Record<string, unknown>; onClose: () => void;
}) {
  const { message } = App.useApp();
  const qc = useQueryClient();
  const [form] = Form.useForm();
  const [error, setError] = useState<string | null>(null);
  const save = useMutation({
    mutationFn: (v: Record<string, unknown>) => (row ? http.put(`${path}/${row.id}`, v) : http.post(path, v)),
    onSuccess: () => {
      message.success('Saved');
      void qc.invalidateQueries({ queryKey: [queryKey] });
      onClose();
    },
    onError: (err) => {
      const f = formErrors(err);
      if (f.length) form.setFields(f as never);
      else setError(errorMessage(err));
    },
  });
  return (
    <Drawer open width={480} destroyOnHidden onClose={onClose} title={row ? row.name : `Add ${noun}`}
      footer={!readOnly && <Flex justify="end" gap={8}><Button onClick={onClose}>Cancel</Button>
        <Button type="primary" loading={save.isPending} onClick={() => form.submit()}>Save</Button></Flex>}>
      {error && <Alert type="error" showIcon title={error} style={{ marginBottom: 16 }} />}
      <Form form={form} layout="vertical" requiredMark={false} disabled={readOnly}
        initialValues={row ? (toForm ? toForm(row) : (row as unknown as Record<string, unknown>)) : { active: true, ...defaults }}
        onFinish={(v) => { setError(null); save.mutate(v); }}>
        {fields}
      </Form>
    </Drawer>
  );
}
