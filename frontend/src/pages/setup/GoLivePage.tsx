import { Card, Flex, Progress, Typography, theme } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { Link } from '@tanstack/react-router';
import { AlertTriangle, CheckCircle2, Circle, HardDriveDownload } from 'lucide-react';
import { PageHeader } from '@/components/PageHeader';
import { RequestState } from '@/components/RequestState';
import { setupApi } from './api';

/** Everything to finish before the first real customer is billed on the system. */
export function GoLivePage() {
  const { token } = theme.useToken();
  const q = useQuery({ queryKey: ['readiness'], queryFn: setupApi.readiness });
  const r = q.data;
  const icon = (s: string) => (s === 'DONE' ? <CheckCircle2 size={20} color={token.colorSuccess} />
    : s === 'WARN' ? <AlertTriangle size={20} color={token.colorWarning} /> : <Circle size={20} color={token.colorTextQuaternary} />);

  return (
    <>
      <PageHeader eyebrow="Getting started" title="Go-live checklist"
        description="Work down the list. Green is done; amber is fine to start with but worth a look." />
      <RequestState loading={q.isLoading} error={q.error} onRetry={() => q.refetch()}>
        {r && (
          <Flex vertical gap={16} style={{ maxWidth: 820 }}>
            <Card size="small">
              <Flex align="center" gap={16}>
                <Progress type="circle" size={64} percent={Math.round((r.done / r.total) * 100)} />
                <div>
                  <Typography.Title level={5} style={{ margin: 0 }}>{r.done} of {r.total} done</Typography.Title>
                  <Typography.Text type="secondary">
                    {r.done === r.total ? 'Ready to sell.' : 'Finish the open items, then start billing at the till.'}
                  </Typography.Text>
                </div>
              </Flex>
            </Card>
            <Card size="small" styles={{ body: { padding: 0 } }}>
              {r.checks.map((c, i) => (
                <Link key={c.key} to={c.link as '/'} style={{ color: 'inherit', display: 'block' }}>
                  <Flex gap={14} align="flex-start" style={{ padding: '14px 16px',
                    borderTop: i ? `1px solid ${token.colorBorderSecondary}` : undefined }}>
                    <span style={{ marginTop: 2 }}>{icon(c.status)}</span>
                    <div style={{ flex: 1 }}>
                      <div style={{ fontWeight: 600 }}>{c.title}</div>
                      <div style={{ color: token.colorTextSecondary, fontSize: 13 }}>{c.detail}</div>
                    </div>
                  </Flex>
                </Link>
              ))}
            </Card>
            <Card size="small">
              <Flex gap={14} align="flex-start">
                <HardDriveDownload size={20} style={{ marginTop: 2 }} />
                <div>
                  <div style={{ fontWeight: 600 }}>Nightly backup</div>
                  <Typography.Text type="secondary" style={{ fontSize: 13 }}>
                    On the shop computer run <code>scripts\backup.ps1</code> once to test it, then schedule it nightly (see README → Backups).
                    Keep one copy on a USB drive and one in the cloud. The system can't check this for you.
                  </Typography.Text>
                </div>
              </Flex>
            </Card>
          </Flex>
        )}
      </RequestState>
    </>
  );
}
