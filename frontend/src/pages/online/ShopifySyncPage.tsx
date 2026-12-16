import { useEffect, useState } from 'react';
import { Alert, App, Button, Card, Col, Flex, Row, Select, Switch, Table, Typography } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { CloudDownload, CloudUpload, RefreshCw } from 'lucide-react';
import { http } from '@/lib/http';
import { errorMessage } from '@/lib/api-error';
import { dateTime } from '@/lib/format';
import { PageHeader } from '@/components/PageHeader';
import { KpiGrid } from '@/components/KpiGrid';
import { StatCard } from '@/components/StatCard';
import { StatusPill } from '@/components/StatusPill';
import type { Branch } from '../admin/api';
import { onlineApi, type RunResult, type SyncRun } from './api';

/** Connect the POS to the Shopify store and watch the sync. */
export function ShopifySyncPage() {
  const { message } = App.useApp();
  const qc = useQueryClient();
  const status = useQuery({ queryKey: ['online-sync'], queryFn: onlineApi.status, refetchInterval: 30_000 });
  const branches = useQuery({ queryKey: ['branches'], queryFn: () => http.get<Branch[]>('/branches') });
  const s = status.data;
  const [loadLocations, setLoadLocations] = useState(false);
  const locations = useQuery({ queryKey: ['shopify-locations'], queryFn: onlineApi.locations, enabled: loadLocations && !!s?.configured });

  const [enabled, setEnabled] = useState(false);
  const [locationId, setLocationId] = useState('');
  const [branchId, setBranchId] = useState<number | undefined>();
  useEffect(() => {
    if (!s) return;
    setEnabled(s.enabled);
    setLocationId(s.locationId);
    setBranchId(s.branchId);
  }, [s]);
  const dirty = !!s && (enabled !== s.enabled || locationId !== s.locationId || branchId !== s.branchId);

  const save = useMutation({
    mutationFn: () => onlineApi.saveSettings({ enabled, locationId, branchId }),
    onSuccess: (d) => { qc.setQueryData(['online-sync'], d); message.success(d.enabled ? 'Sync is on' : 'Sync is off'); },
    onError: (e) => message.error(errorMessage(e)),
  });
  const done = (r: RunResult) => {
    if (r.ok) message.success(r.message); else message.error(r.message);
    void qc.invalidateQueries({ queryKey: ['online-sync'] });
    void qc.invalidateQueries({ queryKey: ['online-orders'] });
  };
  const push = useMutation({ mutationFn: (all: boolean) => onlineApi.pushStock(all), onSuccess: done, onError: (e) => message.error(errorMessage(e)) });
  const pull = useMutation({ mutationFn: onlineApi.pullOrders, onSuccess: done, onError: (e) => message.error(errorMessage(e)) });

  const locationOptions = [
    ...(locations.data ?? []).filter((l) => l.active).map((l) => ({ value: l.id, label: l.name })),
    ...(locationId && !(locations.data ?? []).some((l) => l.id === locationId) ? [{ value: locationId, label: locationId }] : []),
  ];

  return (
    <>
      <PageHeader title="Shopify sync"
        description="The POS is the master for stock. Every minute it sends Shopify what can be sold; every two minutes it reads new and changed orders." />
      {s && !s.configured && (
        <Alert type="warning" showIcon style={{ marginBottom: 16 }} title="Shopify isn't connected yet"
          description={<ol style={{ margin: '8px 0 0', paddingLeft: 18 }}>
            <li>In Shopify admin open Settings → Apps → Develop apps → Create an app.</li>
            <li>Give it these Admin API scopes: read_products, read_inventory, write_inventory, read_orders, read_locations. Install it.</li>
            <li>Copy the Admin API access token into the server's <code>.env</code> as <code>POS_SHOPIFY_ACCESS_TOKEN</code>,
              and <code>POS_SHOPIFY_SHOP_DOMAIN=yourstore.myshopify.com</code>. Restart the POS.</li>
          </ol>} />
      )}
      {s && (
        <KpiGrid minColumnWidth={200} style={{ marginBottom: 20 }}>
          <StatCard variant="hero" tone={s.enabled ? 'success' : 'neutral'} icon={RefreshCw} label="Sync"
            value={s.enabled ? 'On' : 'Off'} delta={s.shopDomain ?? 'Not connected'} />
          <StatCard variant="accent-border" tone="info" icon={CloudUpload} label="Items linked to Shopify" value={s.linkedVariants}
            delta={`${s.pushedVariants} have had stock sent`} />
          <StatCard variant="accent-border" tone="warning" icon={CloudDownload} label="Orders to pack" value={s.openOrders}
            delta={s.needsAttention ? `${s.needsAttention} need a look` : 'Nothing stuck'} />
        </KpiGrid>
      )}
      <Row gutter={[16, 16]}>
        <Col xs={24} xl={10}>
          <Card size="small" title="Settings">
            <Flex vertical gap={16}>
              <Flex align="center" gap={12}>
                <Switch checked={enabled} onChange={setEnabled} disabled={!s?.configured} />
                <span>Run the sync</span>
              </Flex>
              <div>
                <div style={{ fontSize: 12, marginBottom: 4 }}>Shopify location that gets the stock</div>
                <Select style={{ width: '100%' }} value={locationId || undefined} placeholder="Choose a location"
                  disabled={!s?.configured} loading={locations.isFetching} options={locationOptions}
                  onOpenChange={(o) => o && setLoadLocations(true)} onChange={setLocationId}
                  notFoundContent={locations.error ? errorMessage(locations.error) : undefined} />
              </div>
              {(branches.data?.length ?? 0) > 1 && (
                <div>
                  <div style={{ fontSize: 12, marginBottom: 4 }}>Branch whose stock is sold online (orders are packed here)</div>
                  <Select style={{ width: '100%' }} value={branchId} onChange={setBranchId}
                    options={(branches.data ?? []).map((b) => ({ value: b.id, label: b.name }))} />
                </div>
              )}
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                Orders delivered before the sync was first switched on are left alone. Open orders from the last week are picked up and hold their stock.
              </Typography.Text>
              <Button type="primary" disabled={!dirty} loading={save.isPending} onClick={() => save.mutate()}>Save</Button>
            </Flex>
          </Card>
          <Card size="small" title="Run now" style={{ marginTop: 16 }}>
            <Flex gap={8} wrap>
              <Button icon={<CloudUpload size={16} />} disabled={!s?.enabled} loading={push.isPending && push.variables === false}
                onClick={() => push.mutate(false)}>Send stock changes</Button>
              <Button disabled={!s?.enabled} loading={push.isPending && push.variables === true}
                onClick={() => push.mutate(true)}>Re-send all stock</Button>
              <Button icon={<CloudDownload size={16} />} disabled={!s?.enabled} loading={pull.isPending}
                onClick={() => pull.mutate()}>Read orders</Button>
            </Flex>
          </Card>
        </Col>
        <Col xs={24} xl={14}>
          <Card size="small" title="Recent runs" extra={s && <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            Stock {s.lastStock ? dateTime(s.lastStock.finishedAt) : 'never'} · Orders {s.lastOrders ? dateTime(s.lastOrders.finishedAt) : 'never'}
          </Typography.Text>}>
            <Table<SyncRun> rowKey="id" size="small" dataSource={s?.recent ?? []} pagination={{ pageSize: 10, hideOnSinglePage: true }}
              locale={{ emptyText: 'Nothing has run yet' }} columns={[
                { title: 'When', dataIndex: 'finishedAt', width: 170, render: dateTime },
                { title: 'Job', dataIndex: 'kind', width: 80, render: (v: string) => (v === 'STOCK' ? 'Stock' : 'Orders') },
                { title: '', dataIndex: 'ok', width: 90, render: (ok: boolean) => <StatusPill tone={ok ? 'success' : 'error'}>{ok ? 'OK' : 'Failed'}</StatusPill> },
                { title: 'Result', dataIndex: 'message' },
              ]} />
          </Card>
        </Col>
      </Row>
    </>
  );
}
