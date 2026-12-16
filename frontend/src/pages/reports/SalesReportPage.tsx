import { useState } from 'react';
import { Button, Card, Col, Descriptions, Flex, Row, Table, Tabs } from 'antd';
import { Link } from '@tanstack/react-router';
import { useQuery } from '@tanstack/react-query';
import dayjs from 'dayjs';
import { Banknote, Download, Printer, Percent, ReceiptText, TrendingUp, Undo2 } from 'lucide-react';
import { dateOnly as fmtDate, rupees } from '@/lib/format';
import { downloadCsv } from '@/lib/csv';
import { PageHeader } from '@/components/PageHeader';
import { PrintFoot, ReportLetterhead } from '@/components/ReportLetterhead';
import { printSheet } from '@/lib/print';
import { KpiGrid } from '@/components/KpiGrid';
import { StatCard } from '@/components/StatCard';
import { RequestState } from '@/components/RequestState';
import { reportsApi, type SalesReport } from './api';
import { BarList, ColumnChart } from './charts';
import { defaultRange, iso, ReportRange, type Range } from './RangePicker';

const money = (v: number) => <span className="money">{rupees(v)}</span>;
const hourLabel = (h: number) => dayjs().hour(h).format('h A');

export function SalesReportPage() {
  const [range, setRange] = useState<Range>(defaultRange);
  const q = useQuery({
    queryKey: ['report-sales', iso(range[0]), iso(range[1])],
    queryFn: () => reportsApi.sales(iso(range[0]), iso(range[1])),
  });
  const r = q.data;

  return (
    <>
      <PageHeader eyebrow={r?.branchName} title="Sales report"
        description="What sold, what came back and what you earned. Voided bills are left out."
        actions={r && (
          <Flex gap={8}>
            <Button icon={<Printer size={16} />} onClick={() => printSheet('report')}>Print</Button>
            <Button icon={<Download size={16} />} onClick={() => exportSales(r)}>Export</Button>
          </Flex>
        )} />
      <Flex gap={8} wrap style={{ marginBottom: 20 }}>
        <ReportRange value={range} onChange={setRange} />
      </Flex>
      <RequestState loading={q.isLoading} error={q.error} onRetry={() => q.refetch()}>
        {r && (
          <div className="report-sheet">
            <ReportLetterhead printOnly title="Sales report"
              period={`${r.branchName} · ${fmtDate(iso(range[0]))} to ${fmtDate(iso(range[1]))}`} />
            <Body r={r} />
            <PrintFoot />
          </div>
        )}
      </RequestState>
    </>
  );
}

function Body({ r }: { r: SalesReport }) {
  const t = r.totals;
  const o = r.online;
  const hasOnline = o.delivered > 0 || o.returned > 0 || o.open > 0 || Number(o.unpaidCod) > 0 || Number(o.unpaidGateway) > 0;
  const allNet = Number(t.netSales) + Number(o.netSales);
  const allProfit = Number(t.grossProfit) + Number(o.grossProfit);
  const days = r.daily.length;
  const openHours = r.byHour.filter((h) => h.bills > 0);
  const firstHour = openHours[0]?.hour ?? 10;
  const lastHour = openHours[openHours.length - 1]?.hour ?? 22;
  return (
    <>
      <KpiGrid minColumnWidth={200} style={{ marginBottom: 24 }}>
        <StatCard variant="hero" tone="primary" icon={Banknote} label="Net sales" value={rupees(allNet)}
          delta={hasOnline ? `Shop ${rupees(t.netSales)} · Online ${rupees(o.netSales)}` : `${t.bills} bills · ${t.pieces} pieces`} />
        <StatCard variant="accent-border" tone="success" icon={TrendingUp} label="Gross profit" value={rupees(allProfit)}
          delta={allNet ? `${((allProfit / allNet) * 100).toFixed(1)}% margin` : '—'} />
        <StatCard variant="accent-border" tone="info" icon={ReceiptText} label="Average bill" value={rupees(t.averageBill)}
          delta={`Discounts ${rupees(t.discount)}`} />
        <StatCard variant="accent-border" tone={t.returns > 0 ? 'warning' : 'neutral'} icon={Undo2} label="Returns"
          value={rupees(t.returnsTotal)} delta={`${t.returns} returns · ${t.voided} voided`} />
      </KpiGrid>

      <Row gutter={[16, 16]} style={{ marginBottom: 16 }}>
        <Col xs={24} xl={16}>
          <Card title={days > 1 ? 'Net sales by day' : 'Sales by hour'} size="small">
            {days > 1
              ? <ColumnChart format={rupees} data={r.daily.map((d) => ({
                  key: d.date, label: dayjs(d.date).format('D MMM ddd'), value: Number(d.netSales) + Number(d.onlineSales),
                  detail: Number(d.onlineSales) ? `shop ${rupees(d.netSales)} (${d.bills} bills) · online ${rupees(d.onlineSales)}`
                    : `${d.bills} bills · profit ${rupees(d.grossProfit)}`,
                }))} />
              : <ColumnChart format={rupees} data={r.byHour.filter((h) => h.hour >= firstHour && h.hour <= lastHour).map((h) => ({
                  key: String(h.hour), label: hourLabel(h.hour), value: Number(h.sales), detail: `${h.bills} bills`,
                }))} />}
          </Card>
        </Col>
        <Col xs={24} xl={8}>
          <Card title="How customers paid" size="small" style={{ height: '100%' }}>
            <BarList format={rupees} data={r.byMethod.map((m) => ({ key: m.code, label: m.name, value: Number(m.amount) }))} />
            <div style={{ marginTop: 16, fontSize: 12, opacity: 0.7 }}>
              Payments taken on bills. Refunds and credit-note use show under Returns.
            </div>
          </Card>
        </Col>
      </Row>

      {hasOnline && (
        <Card title="Shop and online" size="small" style={{ marginBottom: 16 }}
          extra={<Link to="/online/settlements">COD and payouts</Link>}>
          <Row gutter={[24, 16]}>
            <Col xs={24} lg={10}>
              <BarList format={rupees} data={r.channels.map((c) => ({
                key: c.name, label: c.name, value: Number(c.netSales),
                detail: `${c.orders} ${c.name === 'Shop' ? 'bills' : 'orders'} · profit ${rupees(c.grossProfit)}`,
              }))} />
            </Col>
            <Col xs={24} lg={14}>
              <Descriptions size="small" column={{ xs: 1, md: 2 }} items={[
                { label: 'Orders delivered', children: `${o.delivered} · ${o.pieces} pieces` },
                { label: 'Delivery charges collected', children: rupees(o.shipping) },
                { label: 'Online returns', children: o.returned ? `${o.returned} · ${rupees(o.returnsTotal)}` : '—' },
                { label: 'Orders waiting to pack (now)', children: o.open },
                { label: 'COD not yet paid by couriers', children: rupees(o.unpaidCod) },
                { label: 'Online payments not yet paid out', children: rupees(o.unpaidGateway) },
              ]} />
            </Col>
          </Row>
        </Card>
      )}

      {days > 1 && (
        <Card title="Busy hours" size="small" style={{ marginBottom: 16 }}>
          <ColumnChart height={140} format={rupees} data={r.byHour.filter((h) => h.hour >= firstHour && h.hour <= lastHour).map((h) => ({
            key: String(h.hour), label: hourLabel(h.hour), value: Number(h.sales), detail: `${h.bills} bills`,
          }))} />
        </Card>
      )}

      <Card size="small">
        <Tabs items={[
          {
            key: 'items', label: 'Top items (shop)',
            children: (
              <Table rowKey="variantId" size="small" pagination={false} dataSource={r.topItems} columns={[
                { title: 'Item', dataIndex: 'label' },
                { title: 'SKU', dataIndex: 'sku', width: 150 },
                { title: 'Sold', dataIndex: 'qtySold', align: 'right', width: 80 },
                { title: 'Returned', dataIndex: 'qtyReturned', align: 'right', width: 90 },
                { title: 'Net sales', dataIndex: 'netSales', align: 'right', width: 130, render: money },
                { title: 'Profit', dataIndex: 'grossProfit', align: 'right', width: 130, render: money },
              ]} />
            ),
          },
          {
            key: 'categories', label: 'Categories',
            children: (
              <Table rowKey="name" size="small" pagination={false} dataSource={r.byCategory} columns={[
                { title: 'Category', dataIndex: 'name' },
                { title: 'Pieces', dataIndex: 'pieces', align: 'right', width: 90 },
                { title: 'Net sales', dataIndex: 'netSales', align: 'right', width: 140, render: money },
                { title: 'Profit', dataIndex: 'grossProfit', align: 'right', width: 140, render: money },
                { title: 'Margin', key: 'm', align: 'right', width: 90,
                  render: (_: unknown, c) => (Number(c.netSales) ? `${((Number(c.grossProfit) / Number(c.netSales)) * 100).toFixed(1)}%` : '—') },
              ]} />
            ),
          },
          {
            key: 'salesmen', label: 'Salesmen',
            children: (
              <Table rowKey="id" size="small" pagination={false} dataSource={r.bySalesman}
                locale={{ emptyText: 'No bills had a salesman in this period' }} columns={[
                  { title: 'Salesman', dataIndex: 'name' },
                  { title: 'Bills', dataIndex: 'bills', align: 'right', width: 80 },
                  { title: 'Sales', dataIndex: 'sales', align: 'right', width: 140, render: money },
                  { title: 'Commission', dataIndex: 'commission', align: 'right', width: 140, render: money },
                ]} />
            ),
          },
          {
            key: 'cashiers', label: 'Cashiers',
            children: (
              <Table rowKey="username" size="small" pagination={false} dataSource={r.byCashier} columns={[
                { title: 'Cashier', key: 'n', render: (_: unknown, c) => c.name ?? c.username },
                { title: 'Bills', dataIndex: 'bills', align: 'right', width: 80 },
                { title: 'Sales', dataIndex: 'sales', align: 'right', width: 130, render: money },
                { title: 'Voided', dataIndex: 'voided', align: 'right', width: 80 },
                { title: 'Returns', key: 'r', align: 'right', width: 150,
                  render: (_: unknown, c) => (c.returns ? <>{c.returns} · {rupees(c.returnsTotal)}</> : '—') },
                { title: 'Cash short / over', dataIndex: 'cashDifference', align: 'right', width: 150,
                  render: (v: number) => (Number(v) === 0 ? '—' : <span style={{ color: Number(v) < 0 ? 'var(--ant-color-error)' : undefined }}>
                    {Number(v) < 0 ? 'Short ' : 'Over '}{rupees(Math.abs(Number(v)))}</span>) },
              ]} />
            ),
          },
        ]} />
      </Card>
      <SummaryLine r={r} />
    </>
  );
}

function SummaryLine({ r }: { r: SalesReport }) {
  const t = r.totals;
  return (
    <div style={{ marginTop: 12, fontSize: 12, opacity: 0.7, display: 'flex', gap: 6, alignItems: 'center' }}>
      <Percent size={12} /> Gross {rupees(t.gross)} − discounts {rupees(t.discount)} = billed {rupees(t.billed)} − returns{' '}
      {rupees(t.returnsTotal)} = net {rupees(t.netSales)}. Cost of goods sold {rupees(t.cost)}.
    </div>
  );
}

function exportSales(r: SalesReport) {
  const name = `sales-${r.from}-to-${r.to}`;
  const t = r.totals;
  downloadCsv(`${name}.csv`, ['Section', 'Name', 'Qty / bills', 'Amount', 'Profit'], [
    ['Totals', 'Bills', t.bills, t.billed, ''],
    ['Totals', 'Returns', t.returns, t.returnsTotal, ''],
    ['Totals', 'Net sales', t.pieces, t.netSales, t.grossProfit],
    ...r.daily.map((d) => ['Day', d.date, d.bills, d.netSales, d.grossProfit]),
    ...r.byMethod.map((m) => ['Payment', m.name, '', m.amount, '']),
    ...r.topItems.map((i) => ['Item', `${i.label} (${i.sku})`, i.qtySold - i.qtyReturned, i.netSales, i.grossProfit]),
    ...r.byCategory.map((c) => ['Category', c.name, c.pieces, c.netSales, c.grossProfit]),
    ...r.bySalesman.map((s) => ['Salesman', s.name, s.bills, s.sales, s.commission]),
    ...r.byCashier.map((c) => ['Cashier', c.name ?? c.username, c.bills, c.sales, c.cashDifference]),
    ...r.channels.map((c) => ['Channel', c.name, c.orders, c.netSales, c.grossProfit]),
    ['Online', 'Delivery charges', '', r.online.shipping, ''],
  ]);
}
