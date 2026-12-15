import { useState } from 'react';
import { Alert, App, Button, Card, Col, Descriptions, Flex, Row, Table, Typography, Upload } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Download, FileSpreadsheet, ShoppingBag } from 'lucide-react';
import { download, http } from '@/lib/http';
import { errorMessage } from '@/lib/api-error';
import { PageHeader } from '@/components/PageHeader';
import type { ImportResult } from './api';

function ResultView({ r }: { r: ImportResult }) {
  return (
    <>
      <Alert style={{ margin: '16px 0' }} showIcon type={r.errors.length ? 'warning' : r.dryRun ? 'info' : 'success'}
        title={r.dryRun ? 'Check only — nothing was saved yet' : 'Import finished'}
        description={r.errors.length ? `${r.errors.length} row(s) have problems and will be skipped.` : undefined} />
      <Descriptions size="small" column={2} bordered items={[
        { key: 'r', label: 'Rows read', children: r.rowsRead },
        { key: 'pc', label: 'New products', children: r.productsCreated },
        { key: 'pu', label: 'Updated products', children: r.productsUpdated },
        { key: 'vc', label: 'New sizes/colours', children: r.variantsCreated },
        { key: 'vu', label: 'Updated sizes/colours', children: r.variantsUpdated },
        { key: 'pr', label: 'Price changes', children: r.pricesChanged },
      ]} />
      {r.errors.length > 0 && (
        <Table size="small" rowKey={(e) => `${e.row}-${e.message}`} dataSource={r.errors} style={{ marginTop: 16 }}
          pagination={{ pageSize: 10, hideOnSinglePage: true }}
          columns={[{ title: 'Row', dataIndex: 'row', width: 80 }, { title: 'Problem', dataIndex: 'message' }]} />
      )}
    </>
  );
}

export function ImportPage() {
  const { message } = App.useApp();
  const qc = useQueryClient();
  const [file, setFile] = useState<File | null>(null);
  const [excelResult, setExcelResult] = useState<ImportResult | null>(null);
  const [shopifyResult, setShopifyResult] = useState<ImportResult | null>(null);

  const shopify = useQuery({
    queryKey: ['shopify-status'],
    queryFn: () => http.get<{ configured: boolean; shopDomain: string }>('/catalog/import/shopify'),
  });

  const excel = useMutation({
    mutationFn: (dryRun: boolean) => {
      const form = new FormData();
      form.append('file', file!);
      return http.upload<ImportResult>(`/catalog/import/excel?dryRun=${dryRun}`, form);
    },
    onSuccess: (r) => {
      setExcelResult(r);
      if (!r.dryRun) void qc.invalidateQueries({ queryKey: ['products'] });
    },
    onError: (e) => message.error(errorMessage(e)),
  });

  const shop = useMutation({
    mutationFn: (dryRun: boolean) => http.post<ImportResult>(`/catalog/import/shopify?dryRun=${dryRun}`),
    onSuccess: (r) => {
      setShopifyResult(r);
      if (!r.dryRun) void qc.invalidateQueries({ queryKey: ['products'] });
    },
    onError: (e) => message.error(errorMessage(e)),
  });

  return (
    <>
      <PageHeader title="Import products" description="Running the same import again is safe: existing items are updated, not doubled." />
      <Row gutter={[16, 16]}>
        <Col xs={24} xl={12}>
          <Card title={<Flex align="center" gap={8}><FileSpreadsheet size={18} />From Excel</Flex>}>
            <Typography.Paragraph type="secondary">
              One row per size/colour. Rows with the same article code become one product. Barcode and SKU are made for you when left empty.
            </Typography.Paragraph>
            <Flex gap={8} wrap>
              <Button icon={<Download size={16} />}
                onClick={() => void download('/catalog/import/template', 'products-template.xlsx').catch((e) => message.error(errorMessage(e)))}>
                Download template
              </Button>
              <Upload accept=".xlsx" maxCount={1} beforeUpload={(f) => { setFile(f); setExcelResult(null); return false; }}
                onRemove={() => { setFile(null); setExcelResult(null); }}>
                <Button>Choose file</Button>
              </Upload>
            </Flex>
            <Flex gap={8} style={{ marginTop: 16 }}>
              <Button disabled={!file} loading={excel.isPending && excel.variables === true} onClick={() => excel.mutate(true)}>Check file</Button>
              <Button type="primary" disabled={!excelResult?.dryRun} loading={excel.isPending && excel.variables === false}
                onClick={() => excel.mutate(false)}>Import now</Button>
            </Flex>
            {excelResult && <ResultView r={excelResult} />}
          </Card>
        </Col>
        <Col xs={24} xl={12}>
          <Card title={<Flex align="center" gap={8}><ShoppingBag size={18} />From Shopify</Flex>}>
            {shopify.data && !shopify.data.configured ? (
              <Alert type="info" showIcon title="Shopify isn't connected yet"
                description="In Shopify admin: Settings › Apps › Develop apps › create an app with the read_products scope. Put the shop address and the Admin API token in .env as POS_SHOPIFY_SHOP_DOMAIN and POS_SHOPIFY_ACCESS_TOKEN, then restart." />
            ) : (
              <>
                <Typography.Paragraph type="secondary">
                  Copies every product and size/colour from {shopify.data?.shopDomain || 'your store'}. New products get article code SH-…; rename them here afterwards and later imports keep your names.
                </Typography.Paragraph>
                <Flex gap={8}>
                  <Button loading={shop.isPending && shop.variables === true} onClick={() => shop.mutate(true)}>Check</Button>
                  <Button type="primary" disabled={!shopifyResult?.dryRun} loading={shop.isPending && shop.variables === false}
                    onClick={() => shop.mutate(false)}>Import now</Button>
                </Flex>
                {shopifyResult && <ResultView r={shopifyResult} />}
              </>
            )}
          </Card>
        </Col>
      </Row>
    </>
  );
}
