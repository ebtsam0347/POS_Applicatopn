import { Card, Flex, List, Typography, theme as antdTheme } from 'antd';
import { Link, useNavigate } from '@tanstack/react-router';
import { useQuery } from '@tanstack/react-query';
import { AlertTriangle, Boxes, HandCoins, Package, ArrowRight } from 'lucide-react';
import dayjs from 'dayjs';
import { canDo, useAbility, useAuth } from '@/auth';
import { http } from '@/lib';
import { rupees } from '@/lib/format';
import { PageHeader } from '@/components/PageHeader';
import { KpiGrid } from '@/components/KpiGrid';
import { StatCard } from '@/components/StatCard';
import { Section } from '@/components/Section';
import { StatusPill } from '@/components/StatusPill';
import { EmptyState } from '@/components/EmptyState';
import { CREATE_ACTIONS } from '@/surfaces/shell/Topbar/QuickActions';
import { primaryRoleLabel } from '@/surfaces/shell/Topbar/UserMenu';
import type { Page } from '@/pages/admin/api';
import type { StockRow, SupplierBalance } from '@/pages/inventory/api';

const { useToken } = antdTheme;

function greeting() {
  const h = new Date().getHours();
  return h < 12 ? 'Good morning' : h < 17 ? 'Good afternoon' : 'Good evening';
}

/** Owner's first screen: what the stock is worth, what we owe, and what needs attention. */
export function DashboardPage() {
  const { user } = useAuth();
  const ability = useAbility();
  const navigate = useNavigate();
  const { token } = useToken();
  const can = (p: string) => canDo(ability, p);

  const stockValue = useQuery({
    queryKey: ['stock-value'],
    queryFn: () => http.get<{ value: number }>('/inventory/stock/value'),
    enabled: can('inventory.stock.read'),
  });
  const low = useQuery({
    queryKey: ['stock', 'low', 'dashboard'],
    queryFn: () => http.get<Page<StockRow>>('/inventory/stock?lowOnly=true&size=6'),
    enabled: can('inventory.stock.read'),
  });
  const owe = useQuery({
    queryKey: ['supplier-balances', true],
    queryFn: () => http.get<SupplierBalance[]>('/suppliers/balances?nonZeroOnly=true'),
    enabled: can('party.suppliers.read'),
  });
  const products = useQuery({
    queryKey: ['products', 'count'],
    queryFn: () => http.get<Page<unknown>>('/catalog/products?size=1'),
    enabled: can('catalog.products.read'),
  });

  const owed = (owe.data ?? []).reduce((s, b) => s + Number(b.balance), 0);
  const firstName = user?.fullName.split(' ')[0] ?? '';
  const actions = CREATE_ACTIONS.filter((a) => can(a.permission));

  return (
    <>
      <PageHeader
        eyebrow={`${user ? primaryRoleLabel(user.roles) : ''} · ${dayjs().format('ddd D MMM')} · ${user?.branch?.name ?? 'No branch'}`}
        title={`${greeting()}, ${firstName}`}
        description="What your stock is worth, what you owe suppliers, and what needs your attention today."
        level={1}
      />

      <KpiGrid minColumnWidth={230} style={{ marginBottom: 24 }}>
        {can('inventory.stock.read') && (
          <StatCard
            variant="hero"
            tone="primary"
            icon={Boxes}
            label="Stock value"
            value={stockValue.data ? rupees(stockValue.data.value) : '—'}
            delta="At average cost, this branch"
            onClick={() => void navigate({ to: '/inventory/stock' })}
            ariaLabel="Open stock"
          />
        )}
        {can('party.suppliers.read') && (
          <StatCard
            variant="accent-border"
            tone="warning"
            icon={HandCoins}
            label="We owe suppliers"
            value={owe.data ? rupees(owed) : '—'}
            delta={owe.data ? `${owe.data.length} supplier${owe.data.length === 1 ? '' : 's'}` : undefined}
            onClick={() => void navigate({ to: '/suppliers/balances' })}
            ariaLabel="Open what we owe"
          />
        )}
        {can('inventory.stock.read') && (
          <StatCard
            variant="accent-border"
            tone={(low.data?.total ?? 0) > 0 ? 'error' : 'success'}
            icon={AlertTriangle}
            label="Running low"
            value={low.data ? low.data.total : '—'}
            delta="Items at or below their reorder level"
            onClick={() => void navigate({ to: '/inventory/stock' })}
            ariaLabel="Open stock"
          />
        )}
        {can('catalog.products.read') && (
          <StatCard
            variant="accent-border"
            tone="info"
            icon={Package}
            label="Products"
            value={products.data ? products.data.total : '—'}
            delta="Articles in the catalogue"
            onClick={() => void navigate({ to: '/catalog/products' })}
            ariaLabel="Open products"
          />
        )}
      </KpiGrid>

      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(min(420px, 100%), 1fr))', gap: 16 }}>
        {actions.length > 0 && (
          <Section title="Quick actions" subtitle="The things you do every day.">
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(210px, 1fr))', gap: 12 }}>
              {actions.map((a) => (
                <Link key={a.key} to={a.to as '/'} style={{ color: 'inherit' }}>
                  <Card hoverable size="small" styles={{ body: { padding: 14 } }}>
                    <Flex align="center" gap={12}>
                      <span
                        style={{
                          width: 34, height: 34, borderRadius: 'var(--app-radius-sm)', display: 'grid', placeItems: 'center',
                          background: token.colorPrimaryBg, color: token.colorPrimary, flexShrink: 0,
                        }}
                      >
                        <a.icon size={17} strokeWidth={1.75} />
                      </span>
                      <Typography.Text strong style={{ flex: 1 }}>{a.label}</Typography.Text>
                      <ArrowRight size={14} color={token.colorTextTertiary} />
                    </Flex>
                  </Card>
                </Link>
              ))}
            </div>
          </Section>
        )}

        {can('inventory.stock.read') && (
          <Section
            title="Running low"
            subtitle="Reorder these before they sell out."
            actions={<Link to="/inventory/stock">View stock</Link>}
          >
            {low.data && low.data.items.length === 0 ? (
              <EmptyState size="sm" icon={Boxes} title="Nothing is running low" description="Set a reorder level on a product to get a warning here." />
            ) : (
              <List
                loading={low.isLoading}
                dataSource={low.data?.items ?? []}
                renderItem={(r) => (
                  <List.Item
                    extra={
                      <StatusPill tone={r.qty <= 0 ? 'error' : 'warning'} size="sm">{r.qty <= 0 ? 'Out of stock' : `${r.qty} left`}</StatusPill>
                    }
                  >
                    <List.Item.Meta
                      title={r.productName}
                      description={`${[r.colour, r.size].filter(Boolean).join(' / ')} · ${r.sku} · reorder at ${r.reorderLevel}`}
                    />
                  </List.Item>
                )}
              />
            )}
          </Section>
        )}
      </div>
    </>
  );
}
