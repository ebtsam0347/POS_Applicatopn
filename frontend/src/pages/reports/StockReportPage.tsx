import { useState } from 'react';
import { Button, Card, Col, Flex, InputNumber, Row, Table } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { Boxes, Download, Hourglass, Printer, Tag as TagIcon } from 'lucide-react';
import { dateOnly, rupees } from '@/lib/format';
import { downloadCsv } from '@/lib/csv';
import { PageHeader } from '@/components/PageHeader';
import { PrintFoot, ReportLetterhead } from '@/components/ReportLetterhead';
import { printSheet } from '@/lib/print';
import { KpiGrid } from '@/components/KpiGrid';
import { StatCard } from '@/components/StatCard';
import { RequestState } from '@/components/RequestState';
import { reportsApi } from './api';
import { BarList } from './charts';

const money = (v: number) => <span className="money">{rupees(v)}</span>;

export function StockReportPage() {
  const [slowDays, setSlowDays] = useState(60);
  const q = useQuery({ queryKey: ['report-stock', slowDays], queryFn: () => reportsApi.stock(slowDays) });
  const r = q.data;
  const retail = r?.byCategory.reduce((a, c) => a + Number(c.retailValue), 0) ?? 0;
  const slowValue = r?.slowItems.reduce((a, c) => a + Number(c.value), 0) ?? 0;

  return (
    <>
      <PageHeader eyebrow={r?.branchName} title="Stock report"
        description="What your stock is worth by category, and what is sitting on the shelf without selling."
        actions={r && <Flex gap={8}><Button icon={<Printer size={16} />} onClick={() => printSheet('report')}>Print</Button><Button icon={<Download size={16} />} onClick={() => downloadCsv(`stock-report.csv`,
          ['Section', 'Name', 'Pieces', 'Cost value', 'Retail value / last sold'], [
            ...r.byCategory.map((c) => ['Category', c.name, c.pieces, c.value, c.retailValue]),
            ...r.slowItems.map((s) => ['Not selling', `${s.label} (${s.sku})`, s.pieces, s.value, s.lastSold ?? 'Never']),
          ])}>Export</Button></Flex>} />
      <RequestState loading={q.isLoading} error={q.error} onRetry={() => q.refetch()}>
        {r && (
          <div className="report-sheet">
            <ReportLetterhead printOnly title="Stock report" period={`${r.branchName} · not selling = ${r.slowDays} days`} />
            <KpiGrid minColumnWidth={220} style={{ marginBottom: 24 }}>
              <StatCard variant="hero" tone="primary" icon={Boxes} label="Stock at cost" value={rupees(r.totalValue)}
                delta={`${r.totalPieces.toLocaleString()} pieces`} />
              <StatCard variant="accent-border" tone="info" icon={TagIcon} label="At selling price" value={rupees(retail)}
                delta={retail > 0 ? `${(((retail - Number(r.totalValue)) / retail) * 100).toFixed(0)}% margin built in` : undefined} />
              <StatCard variant="accent-border" tone={r.slowItems.length ? 'warning' : 'success'} icon={Hourglass}
                label={`Not sold in ${r.slowDays} days`} value={rupees(slowValue)} delta={`${r.slowItems.length} items`} />
            </KpiGrid>
            <Row gutter={[16, 16]}>
              <Col xs={24} xl={9}>
                <Card title="Stock value by category" size="small">
                  <BarList format={rupees} data={r.byCategory.map((c) => ({
                    key: c.name, label: c.name, value: Number(c.value), detail: `${c.pieces} pcs`,
                  }))} />
                </Card>
              </Col>
              <Col xs={24} xl={15}>
                <Card size="small" title="Not selling"
                  extra={<Flex gap={8} align="center">Not sold in
                    <InputNumber min={7} max={730} value={slowDays} style={{ width: 80 }}
                      onChange={(v) => v && setSlowDays(v)} /> days</Flex>}>
                  <Table rowKey="variantId" size="small" dataSource={r.slowItems} pagination={{ pageSize: 15, hideOnSinglePage: true }}
                    locale={{ emptyText: 'Everything in stock has sold recently' }} columns={[
                      { title: 'Item', dataIndex: 'label' },
                      { title: 'SKU', dataIndex: 'sku', width: 140 },
                      { title: 'Pieces', dataIndex: 'pieces', align: 'right', width: 80 },
                      { title: 'Cost value', dataIndex: 'value', align: 'right', width: 120, render: money },
                      { title: 'Last sold', dataIndex: 'lastSold', width: 120, render: (v: string | null) => (v ? dateOnly(v) : 'Never') },
                    ]} />
                </Card>
              </Col>
            </Row>
            <PrintFoot />
          </div>
        )}
      </RequestState>
    </>
  );
}
