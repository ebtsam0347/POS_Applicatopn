import { useMemo, useState, type ReactNode } from 'react';
import { Alert, App, AutoComplete, Button, Card, Col, DatePicker, Flex, Input, InputNumber, Row, Segmented, Select, Table, Typography } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import dayjs, { type Dayjs } from 'dayjs';
import { HandCoins, Hourglass } from 'lucide-react';
import { errorMessage } from '@/lib/api-error';
import { dateOnly, dateTime, rupees } from '@/lib/format';
import { useCan } from '@/auth';
import { PageHeader } from '@/components/PageHeader';
import { KpiGrid } from '@/components/KpiGrid';
import { StatCard } from '@/components/StatCard';
import { useAccounts } from '../accounts/AccountSelect';
import { settlementApi, type Settlement, type SettlementKind } from './api';

const COURIERS = ['TCS', 'Leopards', 'M&P', 'PostEx', 'Trax', 'BlueEx', 'Call Courier', 'Rider'];
const GATEWAYS = ['PayFast', 'Safepay', 'JazzCash', 'Easypaisa', 'Bank transfer'];
const NOT_INTO = new Set(['INVENTORY', 'INVENTORY_TRANSIT', 'ACCOUNTS_RECEIVABLE', 'COD_RECEIVABLE', 'GATEWAY_RECEIVABLE',
  'CARD_RECEIVABLE', 'ACCUMULATED_DEPRECIATION']);
const money = (v: number) => <span className="money">{rupees(v)}</span>;

/** Money that comes in later for delivered online orders. */
export function SettlementsPage() {
  const { message, modal } = App.useApp();
  const qc = useQueryClient();
  const canPost = useCan('online.orders.write');
  const [kind, setKind] = useState<SettlementKind>('COD');
  const out = useQuery({ queryKey: ['outstanding', kind], queryFn: () => settlementApi.outstanding(kind) });
  const past = useQuery({ queryKey: ['settlements', kind], queryFn: () => settlementApi.list(kind) });
  const accounts = useAccounts();
  const into = useMemo(() => (accounts.data ?? []).filter((a) => a.type === 'ASSET' && a.postable && a.active
    && !NOT_INTO.has(a.systemKey ?? '') && a.code.startsWith('11')), [accounts.data]);

  const [selected, setSelected] = useState<number[]>([]);
  const [payer, setPayer] = useState('');
  const [date, setDate] = useState<Dayjs>(dayjs());
  const [accountId, setAccountId] = useState<number | undefined>();
  const [charges, setCharges] = useState<number | null>(0);
  const [reference, setReference] = useState('');
  const [error, setError] = useState<string | null>(null);

  const picked = (out.data?.orders ?? []).filter((o) => selected.includes(o.orderId));
  const total = Math.round(picked.reduce((s, o) => s + Number(o.total), 0) * 100) / 100;
  const received = Math.round((total - (charges ?? 0)) * 100) / 100;
  const bankDefault = into.find((a) => a.systemKey === 'BANK')?.id;
  const account = accountId ?? bankDefault;
  const ready = picked.length > 0 && payer.trim() && account && received >= 0;

  const settle = useMutation({
    mutationFn: () => settlementApi.settle({ kind, payer: payer.trim(), date: date.format('YYYY-MM-DD'), accountId: account!,
      orderIds: selected, charges: charges ?? 0, reference: reference || undefined }),
    onSuccess: (s) => {
      message.success(`${s.settlementNo}: ${rupees(s.received)} received for ${s.orders} order(s)`);
      setSelected([]); setCharges(0); setReference(''); setError(null);
      void qc.invalidateQueries({ queryKey: ['outstanding'] });
      void qc.invalidateQueries({ queryKey: ['settlements'] });
    },
    onError: (e) => setError(errorMessage(e)),
  });

  const switchKind = (k: SettlementKind) => { setKind(k); setSelected([]); setPayer(''); setError(null); };

  return (
    <>
      <PageHeader title="COD and payouts"
        description="Couriers pay the cash they collected, and payment gateways pay out card and wallet orders, some days after delivery. Tick the orders a payment covers and record it." />
      <Segmented value={kind} onChange={(v) => switchKind(v as SettlementKind)} style={{ marginBottom: 16 }}
        options={[{ value: 'COD', label: 'Cash on delivery (couriers)' }, { value: 'GATEWAY', label: 'Paid online (gateways)' }]} />
      {out.data && (
        <KpiGrid minColumnWidth={220} style={{ marginBottom: 16 }}>
          <StatCard variant="hero" tone="primary" icon={HandCoins} label={kind === 'COD' ? 'Couriers still owe' : 'Gateways still owe'}
            value={rupees(out.data.total)} delta={`${out.data.count} delivered order(s)`} />
          <StatCard variant="accent-border" tone={Number(out.data.olderThan7Days) > 0 ? 'warning' : 'success'} icon={Hourglass}
            label="Waiting more than 7 days" value={rupees(out.data.olderThan7Days)} />
        </KpiGrid>
      )}
      <Row gutter={[16, 16]}>
        <Col xs={24} xl={15}>
          <Card size="small" title="Delivered, not yet paid">
            <Table rowKey="orderId" size="small" loading={out.isLoading} dataSource={out.data?.orders ?? []}
              pagination={{ pageSize: 50, hideOnSinglePage: true }}
              rowSelection={canPost ? { selectedRowKeys: selected, onChange: (k) => setSelected(k as number[]) } : undefined}
              locale={{ emptyText: 'Nothing waiting' }} columns={[
                { title: 'Order', dataIndex: 'orderName', width: 100 },
                { title: 'Delivered', dataIndex: 'fulfilledAt', width: 130, render: dateOnly },
                { title: 'Customer', key: 'c', render: (_, o) => [o.customerName, o.city].filter(Boolean).join(' · ') || '—' },
                { title: 'Days', dataIndex: 'days', width: 70, align: 'right',
                  render: (v: number) => <span style={{ color: v > 7 ? 'var(--ant-color-warning-text)' : undefined }}>{v}</span> },
                { title: 'Amount', dataIndex: 'total', width: 120, align: 'right', render: money },
              ]} />
          </Card>
        </Col>
        <Col xs={24} xl={9}>
          {canPost && (
            <Card size="small" title="Record a payment">
              {error && <Alert type="error" showIcon title={error} style={{ marginBottom: 12 }} />}
              <Flex vertical gap={12}>
                <Field label={kind === 'COD' ? 'Courier' : 'Gateway'}>
                  <AutoComplete value={payer} onChange={setPayer} style={{ width: '100%' }} placeholder={kind === 'COD' ? 'e.g. TCS' : 'e.g. PayFast'}
                    options={(kind === 'COD' ? COURIERS : GATEWAYS).map((v) => ({ value: v }))}
                    filterOption={(i, o) => String(o?.value ?? '').toLowerCase().includes(i.toLowerCase())} />
                </Field>
                <Flex gap={12}>
                  <Field label="Date received">
                    <DatePicker value={date} allowClear={false} format="DD MMM YYYY" style={{ width: '100%' }}
                      disabledDate={(d) => d.isAfter(dayjs(), 'day')} onChange={(d) => d && setDate(d)} />
                  </Field>
                  <Field label="Reference">
                    <Input value={reference} maxLength={80} placeholder="Slip / CPR no." onChange={(e) => setReference(e.target.value)} />
                  </Field>
                </Flex>
                <Field label="Came into">
                  <Select value={account} onChange={setAccountId} style={{ width: '100%' }} placeholder="Account"
                    options={into.map((a) => ({ value: a.id, label: `${a.code} · ${a.name}` }))} />
                </Field>
                <Field label={kind === 'COD' ? 'Courier charges kept' : 'Gateway fees kept'}>
                  <InputNumber min={0} precision={2} value={charges} onChange={setCharges} style={{ width: '100%' }} prefix="Rs" />
                </Field>
                <div style={{ fontSize: 13 }}>
                  <Flex justify="space-between"><span>{picked.length} order(s) ticked</span>{money(total)}</Flex>
                  <Flex justify="space-between"><span>Less charges</span><span className="money">− {rupees(charges ?? 0)}</span></Flex>
                  <Flex justify="space-between" style={{ fontWeight: 700, fontSize: 15, marginTop: 4 }}>
                    <span>Received</span><span className="money" style={{ color: received < 0 ? 'var(--ant-color-error)' : undefined }}>{rupees(received)}</span>
                  </Flex>
                </div>
                <Button type="primary" disabled={!ready} loading={settle.isPending}
                  onClick={() => modal.confirm({
                    title: `Record ${rupees(received)} from ${payer}?`,
                    content: `${picked.length} order(s) worth ${rupees(total)}, less ${rupees(charges ?? 0)} charges, into ${into.find((a) => a.id === account)?.name}.`,
                    okText: 'Record', onOk: () => settle.mutateAsync(),
                  })}>Record payment</Button>
              </Flex>
            </Card>
          )}
        </Col>
      </Row>
      <Card size="small" title="Payments recorded" style={{ marginTop: 16 }}>
        <Table<Settlement> rowKey="id" size="small" loading={past.isLoading} dataSource={past.data ?? []}
          pagination={{ pageSize: 15, hideOnSinglePage: true }} locale={{ emptyText: 'None yet' }} columns={[
            { title: 'No.', dataIndex: 'settlementNo', width: 150 },
            { title: 'Date', dataIndex: 'settledOn', width: 120, render: dateOnly },
            { title: kind === 'COD' ? 'Courier' : 'Gateway', dataIndex: 'payer' },
            { title: 'Orders', dataIndex: 'orders', width: 80, align: 'right' },
            { title: 'Orders total', dataIndex: 'ordersTotal', width: 130, align: 'right', render: money },
            { title: 'Charges', dataIndex: 'charges', width: 110, align: 'right', render: money },
            { title: 'Received', dataIndex: 'received', width: 130, align: 'right', render: (v: number) => <strong>{money(v)}</strong> },
            { title: 'Into', dataIndex: 'accountName', width: 150 },
            { title: 'By', key: 'by', width: 170, render: (_, s) => <Typography.Text type="secondary" style={{ fontSize: 12 }}>
              {s.createdBy} · {dateTime(s.createdAt)}</Typography.Text> },
          ]} />
      </Card>
    </>
  );
}

function Field({ label, children }: { label: string; children: ReactNode }) {
  return <div style={{ flex: 1 }}><div style={{ fontSize: 12, marginBottom: 4 }}>{label}</div>{children}</div>;
}
