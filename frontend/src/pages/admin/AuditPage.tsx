import { useState } from 'react';
import { DatePicker, Flex, Input, Select, Table, Typography } from 'antd';
import { useQuery } from '@tanstack/react-query';
import dayjs, { type Dayjs } from 'dayjs';
import { http } from '@/lib/http';
import { dateTime } from '@/lib/format';
import { PageHeader } from '@/components/PageHeader';
import type { AuditRow, Page } from './api';

const ACTIONS = [
  { value: '', label: 'All activity' },
  { value: 'login', label: 'Sign-ins' },
  { value: 'user.', label: 'User changes' },
  { value: 'role.', label: 'Role changes' },
  { value: 'override.', label: 'Manager approvals' },
  { value: 'settings.', label: 'Settings' },
  { value: 'branch.', label: 'Branches' },
];

const LABELS: Record<string, string> = {
  'login.success': 'Signed in',
  'login.failed': 'Sign-in failed',
  logout: 'Signed out',
  'password.changed': 'Changed password',
  'user.created': 'Created user',
  'user.updated': 'Edited user',
  'user.enabled': 'Enabled user',
  'user.disabled': 'Disabled user',
  'user.roles-changed': 'Changed roles',
  'user.password-reset': 'Reset password',
  'user.unlocked': 'Unlocked user',
  'user.signed-out': 'Signed user out',
  'role.created': 'Created role',
  'role.updated': 'Edited role',
  'role.deleted': 'Deleted role',
  'override.approved': 'Approved at till',
  'override.refused': 'Approval refused',
  'override.failed': 'Approval: wrong password',
  'settings.updated': 'Changed settings',
  'branch.created': 'Created branch',
  'branch.updated': 'Edited branch',
  'session.token-reuse': 'Signed out everywhere (copied sign-in detected)',
  'unlock.failed': 'Screen unlock failed',
  'password-change.failed': 'Password change: wrong current password',
};

export function AuditPage() {
  const [action, setAction] = useState('');
  const [actor, setActor] = useState('');
  const [range, setRange] = useState<[Dayjs, Dayjs]>([dayjs().subtract(7, 'day'), dayjs()]);
  const [page, setPage] = useState(0);

  const params = new URLSearchParams({
    action, actor: actor.trim(), from: range[0].format('YYYY-MM-DD'), to: range[1].format('YYYY-MM-DD'),
    page: String(page), size: '50',
  });
  const log = useQuery({
    queryKey: ['audit', params.toString()],
    queryFn: () => http.get<Page<AuditRow>>(`/audit?${params}`),
  });

  return (
    <>
      <PageHeader title="Activity log" description="Who did what and when. Entries can't be changed or deleted." />
      <Flex gap={8} wrap style={{ marginBottom: 16 }}>
        <Select value={action} options={ACTIONS} style={{ width: 200 }} onChange={(v) => { setAction(v); setPage(0); }} />
        <Input placeholder="Username" allowClear style={{ width: 200 }} onChange={(e) => { setActor(e.target.value); setPage(0); }} />
        <DatePicker.RangePicker value={range} allowClear={false}
          onChange={(v) => { if (v?.[0] && v[1]) { setRange([v[0], v[1]]); setPage(0); } }} />
      </Flex>
      <Table<AuditRow>
        rowKey="id"
        size="middle"
        loading={log.isLoading}
        dataSource={log.data?.items ?? []}
        scroll={{ x: 800 }}
        pagination={{
          current: page + 1, pageSize: 50, total: log.data?.total ?? 0, showSizeChanger: false,
          onChange: (p) => setPage(p - 1),
        }}
        columns={[
          { title: 'When', dataIndex: 'occurredAt', width: 190, render: (v: string) => dateTime(v) },
          { title: 'Who', dataIndex: 'actor', width: 160 },
          { title: 'What', dataIndex: 'action', render: (v: string) => LABELS[v] ?? v },
          {
            title: 'Details', key: 'details', render: (_, r) => (
              <Typography.Text type="secondary" style={{ fontSize: 13 }}>
                {[r.entityType !== 'settings' && r.entityId ? `${r.entityType} #${r.entityId}` : null, r.details]
                  .filter(Boolean).join(' · ') || '—'}
              </Typography.Text>
            ),
          },
          { title: 'IP', dataIndex: 'ipAddress', width: 130, render: (v: string | null) => v ?? '—' },
        ]}
      />
    </>
  );
}
