import { App, Button, Card, Col, Descriptions, List, Popconfirm, Row, Tag } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useAuth } from '@/auth/AuthProvider';
import { http } from '@/lib/http';
import { errorMessage } from '@/lib/api-error';
import { dateTime, device } from '@/lib/format';
import { PageHeader } from '@/components/PageHeader';
import { PasswordForm } from '@/components/PasswordForm';

type SessionRow = { id: number; userAgent: string | null; ipAddress: string | null; lastUsedAt: string; current: boolean };

export function AccountPage() {
  const { user } = useAuth();
  const { message } = App.useApp();
  const qc = useQueryClient();
  const sessions = useQuery({ queryKey: ['me', 'sessions'], queryFn: () => http.get<SessionRow[]>('/auth/me/sessions') });
  const revoke = useMutation({
    mutationFn: (id: number) => http.del(`/auth/me/sessions/${id}`),
    onSuccess: () => {
      message.success('Device signed out');
      void qc.invalidateQueries({ queryKey: ['me', 'sessions'] });
    },
    onError: (e) => message.error(errorMessage(e)),
  });

  if (!user) return null;
  return (
    <>
      <PageHeader title="My account" />
      <Row gutter={[16, 16]}>
        <Col xs={24} lg={12}>
          <Card title="Profile">
            <Descriptions column={1} items={[
              { key: 'n', label: 'Name', children: user.fullName },
              { key: 'u', label: 'Username', children: user.username },
              { key: 'r', label: 'Roles', children: user.roles.map((r) => <Tag key={r}>{r}</Tag>) },
              { key: 'b', label: 'Working in', children: user.branch?.name ?? '—' },
            ]} />
          </Card>
          <Card title="Change password" style={{ marginTop: 16 }}>
            <PasswordForm />
          </Card>
        </Col>
        <Col xs={24} lg={12}>
          <Card title="Signed-in devices">
            <List loading={sessions.isLoading} dataSource={sessions.data ?? []} renderItem={(s) => (
              <List.Item actions={s.current ? [<Tag key="c" color="blue">This device</Tag>] : [
                <Popconfirm key="o" title="Sign this device out?" onConfirm={() => revoke.mutate(s.id)}>
                  <Button size="small">Sign out</Button>
                </Popconfirm>,
              ]}>
                <List.Item.Meta title={device(s.userAgent)}
                  description={`Last used ${dateTime(s.lastUsedAt)}${s.ipAddress ? ` · ${s.ipAddress}` : ''}`} />
              </List.Item>
            )} />
          </Card>
        </Col>
      </Row>
    </>
  );
}
