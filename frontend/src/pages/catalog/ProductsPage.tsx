import { useEffect, useMemo, useState } from 'react';
import { useNavigate, useSearch } from '@tanstack/react-router';
import {
  Alert, App, Badge, Button, Divider, Drawer, Flex, Form, Input, InputNumber, Popover, Select, Switch, Table, Tag,
  Typography,
} from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { History, Plus, Search } from 'lucide-react';
import { http } from '@/lib/http';
import { errorMessage, formErrors } from '@/lib/api-error';
import { dateTime, rupees } from '@/lib/format';
import { useDebounced } from '@/lib/use-debounced';
import { useCan } from '@/auth/ability';
import { PageHeader } from '@/components/PageHeader';
import type { Page } from '../admin/api';
import { optionsLabel, type Category, type Product, type ProductSummary, type Variant } from './api';

const SIZE_PRESETS: Record<string, string[]> = {
  'S – XXL': ['S', 'M', 'L', 'XL', 'XXL'],
  'Waist 28 – 38': ['28', '30', '32', '34', '36', '38'],
};

export function ProductsPage() {
  const [q, setQ] = useState('');
  const [categoryId, setCategoryId] = useState<number | undefined>();
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  // The search palette opens a product with /catalog/products?open=<id>.
  const search = useSearch({ strict: false }) as { open?: number };
  const navigate = useNavigate();
  const [openId, setOpenId] = useState<number | null>(search.open ?? null);
  useEffect(() => {
    if (search.open) setOpenId(search.open);
  }, [search.open]);
  const term = useDebounced(q);
  const canWrite = useCan('catalog.products.write');

  const categories = useQuery({ queryKey: ['categories'], queryFn: () => http.get<Category[]>('/catalog/categories') });
  const params = new URLSearchParams({ q: term, page: String(page), size: '50' });
  if (categoryId) params.set('categoryId', String(categoryId));
  const products = useQuery({
    queryKey: ['products', params.toString()],
    queryFn: () => http.get<Page<ProductSummary>>(`/catalog/products?${params}`),
  });

  return (
    <>
      <PageHeader title="Products" description="Articles with their sizes, colours, barcodes and prices."
        actions={canWrite && (
          <Button type="primary" icon={<Plus size={16} />} onClick={() => setCreating(true)}>Add product</Button>
        )} />
      <Flex gap={8} wrap style={{ marginBottom: 16 }}>
        <Input allowClear prefix={<Search size={16} />} placeholder="Name, article, SKU or scan a barcode"
          style={{ width: 320 }} onChange={(e) => { setQ(e.target.value); setPage(0); }} />
        <Select allowClear placeholder="All categories" style={{ width: 200 }} value={categoryId}
          onChange={(v) => { setCategoryId(v); setPage(0); }}
          options={(categories.data ?? []).map((c) => ({ value: c.id, label: c.name }))} />
      </Flex>
      <Table<ProductSummary>
        rowKey="id"
        loading={products.isLoading}
        dataSource={products.data?.items ?? []}
        scroll={{ x: 760 }}
        onRow={(p) => ({ onClick: () => setOpenId(p.id), style: { cursor: 'pointer' } })}
        pagination={{ current: page + 1, pageSize: 50, total: products.data?.total ?? 0, showSizeChanger: false,
          onChange: (p) => setPage(p - 1), hideOnSinglePage: true }}
        columns={[
          {
            title: 'Product', key: 'name', render: (_, p) => (
              <div>
                <Typography.Text strong>{p.name}</Typography.Text>
                <Typography.Text type="secondary" style={{ display: 'block', fontSize: 13 }}>{p.articleCode}</Typography.Text>
              </div>
            ),
          },
          { title: 'Category', dataIndex: 'categoryName', render: (v: string | null) => v ?? '—' },
          { title: 'Season', dataIndex: 'season', render: (v: string | null) => v ?? '—' },
          { title: 'Sizes/colours', dataIndex: 'variantCount', align: 'right' },
          {
            title: 'Price', key: 'price', align: 'right', render: (_, p) => p.minPrice == null ? '—'
              : p.minPrice === p.maxPrice ? rupees(p.minPrice) : `${rupees(p.minPrice)} – ${rupees(p.maxPrice!)}`,
          },
          { title: 'Status', dataIndex: 'active', render: (a: boolean) => <Badge status={a ? 'success' : 'default'} text={a ? 'On sale' : 'Off'} /> },
        ]}
      />
      {creating && <CreateProductDrawer categories={categories.data ?? []} onClose={() => setCreating(false)}
        onCreated={(id) => { setCreating(false); setOpenId(id); }} />}
      {openId != null && <ProductDrawer id={openId} categories={categories.data ?? []} onClose={() => {
        setOpenId(null);
        if (search.open) void navigate({ to: '/catalog/products', search: {}, replace: true });
      }} />}
    </>
  );
}

type CreateValues = {
  articleCode: string; name: string; categoryId?: number; season?: string; description?: string;
  sizes: string[]; colours: string[]; price: number; reorderLevel?: number;
};

function CreateProductDrawer({ categories, onClose, onCreated }: {
  categories: Category[]; onClose: () => void; onCreated: (id: number) => void;
}) {
  const { message } = App.useApp();
  const qc = useQueryClient();
  const [form] = Form.useForm<CreateValues>();
  const [error, setError] = useState<string | null>(null);
  const sizes = Form.useWatch('sizes', form) ?? [];
  const colours = Form.useWatch('colours', form) ?? [];
  const count = Math.max(sizes.length, 1) * Math.max(colours.length, 1);

  const save = useMutation({
    mutationFn: (v: CreateValues) => http.post<Product>('/catalog/products', v),
    onSuccess: (p) => {
      message.success(`${p.name} added with ${p.variants.length} barcode${p.variants.length === 1 ? '' : 's'}`);
      void qc.invalidateQueries({ queryKey: ['products'] });
      onCreated(p.id);
    },
    onError: (err) => {
      const fields = formErrors(err);
      if (fields.length) form.setFields(fields as never);
      else setError(errorMessage(err));
    },
  });

  return (
    <Drawer open width={560} title="Add product" onClose={onClose} destroyOnHidden
      footer={<Flex justify="space-between" align="center">
        <Typography.Text type="secondary">{count} size/colour {count === 1 ? 'item' : 'items'} will be made</Typography.Text>
        <Flex gap={8}><Button onClick={onClose}>Cancel</Button>
          <Button type="primary" loading={save.isPending} onClick={() => form.submit()}>Add product</Button></Flex>
      </Flex>}>
      {error && <Alert type="error" showIcon title={error} style={{ marginBottom: 16 }} />}
      <Form form={form} layout="vertical" requiredMark={false} initialValues={{ sizes: [], colours: [] }}
        onFinish={(v) => { setError(null); save.mutate(v); }}>
        <Flex gap={12}>
          <Form.Item name="articleCode" label="Article code" style={{ flex: 1 }}
            rules={[{ required: true, message: 'Required' }, { pattern: /^[A-Za-z0-9-]{2,30}$/, message: 'Letters, digits, dashes' }]}>
            <Input placeholder="UG-BJ-01" />
          </Form.Item>
          <Form.Item name="price" label="Price (Rs)" style={{ width: 160 }} rules={[{ required: true, message: 'Required' }]}>
            <InputNumber min={0} style={{ width: '100%' }} />
          </Form.Item>
        </Flex>
        <Form.Item name="name" label="Name" rules={[{ required: true, message: 'Required' }]}>
          <Input placeholder="Premium Full-Zip Bomber Jacket" />
        </Form.Item>
        <Flex gap={12}>
          <Form.Item name="categoryId" label="Category" style={{ flex: 1 }}>
            <Select allowClear options={categories.filter((c) => c.active).map((c) => ({ value: c.id, label: c.name }))} />
          </Form.Item>
          <Form.Item name="season" label="Season" style={{ flex: 1 }}><Input placeholder="Winter 2026" /></Form.Item>
        </Flex>
        <Form.Item name="sizes" label="Sizes" extra={
          <Flex gap={8} style={{ marginTop: 4 }}>
            {Object.entries(SIZE_PRESETS).map(([label, list]) => (
              <Button key={label} size="small" onClick={() => form.setFieldValue('sizes', list)}>{label}</Button>
            ))}
          </Flex>
        }>
          <Select mode="tags" placeholder="Type a size and press Enter" tokenSeparators={[',']} />
        </Form.Item>
        <Form.Item name="colours" label="Colours">
          <Select mode="tags" placeholder="Type a colour and press Enter" tokenSeparators={[',']} />
        </Form.Item>
        <Form.Item name="reorderLevel" label="Reorder when stock falls to" extra="Per size/colour. 0 = no alert.">
          <InputNumber min={0} style={{ width: 160 }} />
        </Form.Item>
        <Form.Item name="description" label="Description"><Input.TextArea rows={2} /></Form.Item>
      </Form>
    </Drawer>
  );
}

function ProductDrawer({ id, categories, onClose }: { id: number; categories: Category[]; onClose: () => void }) {
  const { message } = App.useApp();
  const qc = useQueryClient();
  const canWrite = useCan('catalog.products.write');
  const canPrice = useCan('catalog.prices.write');
  const [form] = Form.useForm();
  const [error, setError] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);

  const product = useQuery({ queryKey: ['product', id], queryFn: () => http.get<Product>(`/catalog/products/${id}`) });
  const refresh = () => {
    void qc.invalidateQueries({ queryKey: ['product', id] });
    void qc.invalidateQueries({ queryKey: ['products'] });
  };

  const save = useMutation({
    mutationFn: (v: Record<string, unknown>) => http.put<Product>(`/catalog/products/${id}`, v),
    onSuccess: () => { message.success('Saved'); refresh(); },
    onError: (err) => {
      const fields = formErrors(err);
      if (fields.length) form.setFields(fields as never);
      else setError(errorMessage(err));
    },
  });
  const updateVariant = useMutation({
    mutationFn: ({ variantId, body }: { variantId: number; body: Record<string, unknown> }) =>
      http.put<Variant>(`/catalog/variants/${variantId}`, body),
    onSuccess: () => { message.success('Saved'); refresh(); },
    onError: (e) => { message.error(errorMessage(e)); refresh(); },
  });

  const p = product.data;
  return (
    <Drawer open width={860} onClose={onClose} destroyOnHidden loading={product.isLoading}
      title={p ? <Flex align="center" gap={8}>{p.name}{p.onShopify && <Tag color="green">On Shopify</Tag>}</Flex> : 'Product'}
      footer={canWrite && <Flex justify="end"><Button type="primary" loading={save.isPending} onClick={() => form.submit()}>Save product</Button></Flex>}>
      {p && (
        <>
          {error && <Alert type="error" showIcon title={error} style={{ marginBottom: 16 }} />}
          <Form form={form} layout="vertical" requiredMark={false} disabled={!canWrite}
            initialValues={{ articleCode: p.articleCode, name: p.name, categoryId: p.categoryId ?? undefined,
              season: p.season ?? '', description: p.description ?? '', active: p.active }}
            onFinish={(v) => { setError(null); save.mutate(v); }}>
            <Flex gap={12} wrap>
              <Form.Item name="articleCode" label="Article code" style={{ width: 180 }}
                rules={[{ required: true, message: 'Required' }, { pattern: /^[A-Za-z0-9-]{2,30}$/, message: 'Letters, digits, dashes' }]}>
                <Input />
              </Form.Item>
              <Form.Item name="name" label="Name" style={{ flex: 1, minWidth: 240 }} rules={[{ required: true, message: 'Required' }]}>
                <Input />
              </Form.Item>
            </Flex>
            <Flex gap={12} wrap>
              <Form.Item name="categoryId" label="Category" style={{ width: 220 }}>
                <Select allowClear options={categories.map((c) => ({ value: c.id, label: c.name }))} />
              </Form.Item>
              <Form.Item name="season" label="Season" style={{ width: 200 }}><Input /></Form.Item>
              <Form.Item name="active" label="On sale" valuePropName="checked"><Switch /></Form.Item>
            </Flex>
          </Form>
          <Divider style={{ margin: '8px 0 16px' }} />
          <Flex justify="space-between" align="center" style={{ marginBottom: 12 }}>
            <Typography.Title level={5} style={{ margin: 0 }}>Sizes and colours</Typography.Title>
            {canWrite && <Button size="small" icon={<Plus size={14} />} onClick={() => setAdding(true)}>Add size/colour</Button>}
          </Flex>
          <Table<Variant>
            rowKey="id" size="small" pagination={false} dataSource={p.variants} scroll={{ x: 720 }}
            columns={[
              { title: 'Colour / size', key: 'opt', render: (_, v) => optionsLabel(v) },
              { title: 'SKU', dataIndex: 'sku' },
              {
                title: 'Barcode', key: 'barcode', render: (_, v) => canWrite ? (
                  <Typography.Text editable={{ onChange: (val) => val !== v.barcode && updateVariant.mutate({ variantId: v.id, body: { barcode: val } }) }}
                    style={{ fontFamily: 'ui-monospace, monospace' }}>{v.barcode}</Typography.Text>
                ) : <span style={{ fontFamily: 'ui-monospace, monospace' }}>{v.barcode}</span>,
              },
              {
                title: 'Price', key: 'price', align: 'right', width: 170, render: (_, v) => (
                  <Flex gap={6} justify="end" align="center">
                    {canPrice ? (
                      <InputNumber size="small" min={0} defaultValue={v.price} style={{ width: 110 }}
                        onBlur={(e) => {
                          const n = Number(e.target.value.replace(/,/g, ''));
                          if (!Number.isNaN(n) && n !== v.price) updateVariant.mutate({ variantId: v.id, body: { price: n } });
                        }} />
                    ) : rupees(v.price)}
                    <PriceHistory variantId={v.id} />
                  </Flex>
                ),
              },
              {
                title: 'Reorder at', key: 'reorder', width: 110, render: (_, v) => canWrite ? (
                  <InputNumber size="small" min={0} defaultValue={v.reorderLevel} style={{ width: 80 }}
                    onBlur={(e) => {
                      const n = Number(e.target.value);
                      if (!Number.isNaN(n) && n !== v.reorderLevel) updateVariant.mutate({ variantId: v.id, body: { reorderLevel: n } });
                    }} />
                ) : v.reorderLevel,
              },
              {
                title: 'On sale', key: 'active', width: 80, render: (_, v) => (
                  <Switch size="small" checked={v.active} disabled={!canWrite}
                    onChange={(checked) => updateVariant.mutate({ variantId: v.id, body: { active: checked } })} />
                ),
              },
            ]}
          />
          {adding && <AddVariant productId={id} defaultPrice={p.variants[0]?.price ?? 0}
            onDone={() => { setAdding(false); refresh(); }} onCancel={() => setAdding(false)} />}
        </>
      )}
    </Drawer>
  );
}

function AddVariant({ productId, defaultPrice, onDone, onCancel }: {
  productId: number; defaultPrice: number; onDone: () => void; onCancel: () => void;
}) {
  const { message } = App.useApp();
  const [form] = Form.useForm();
  const add = useMutation({
    mutationFn: (v: Record<string, unknown>) => http.post(`/catalog/products/${productId}/variants`, v),
    onSuccess: () => { message.success('Added'); onDone(); },
    onError: (e) => message.error(errorMessage(e)),
  });
  return (
    <Form form={form} layout="inline" style={{ marginTop: 16, rowGap: 8 }} initialValues={{ price: defaultPrice }}
      onFinish={(v) => add.mutate(v)}>
      <Form.Item name="colour"><Input placeholder="Colour" style={{ width: 120 }} /></Form.Item>
      <Form.Item name="size"><Input placeholder="Size" style={{ width: 90 }} /></Form.Item>
      <Form.Item name="price" rules={[{ required: true, message: 'Price' }]}><InputNumber min={0} placeholder="Price" style={{ width: 110 }} /></Form.Item>
      <Form.Item name="barcode"><Input placeholder="Barcode (optional)" style={{ width: 170 }} /></Form.Item>
      <Button type="primary" htmlType="submit" loading={add.isPending}>Add</Button>
      <Button type="text" onClick={onCancel}>Cancel</Button>
    </Form>
  );
}

function PriceHistory({ variantId }: { variantId: number }) {
  const [open, setOpen] = useState(false);
  const history = useQuery({
    queryKey: ['price-history', variantId],
    queryFn: () => http.get<{ oldPrice: number; newPrice: number; reason: string | null; changedAt: string; changedBy: string }[]>(
      `/catalog/variants/${variantId}/price-history`),
    enabled: open,
  });
  const content = useMemo(() => (
    history.data?.length ? (
      <div style={{ maxWidth: 320 }}>
        {history.data.map((h, i) => (
          <div key={i} style={{ padding: '4px 0' }}>
            <Typography.Text strong>{rupees(h.oldPrice)} → {rupees(h.newPrice)}</Typography.Text>
            <Typography.Text type="secondary" style={{ display: 'block', fontSize: 12 }}>
              {dateTime(h.changedAt)} · {h.changedBy}{h.reason ? ` · ${h.reason}` : ''}
            </Typography.Text>
          </div>
        ))}
      </div>
    ) : <Typography.Text type="secondary">No price changes yet</Typography.Text>
  ), [history.data]);
  return (
    <Popover title="Price changes" trigger="click" open={open} onOpenChange={setOpen} content={content}>
      <Button size="small" type="text" aria-label="Price history" icon={<History size={14} />} />
    </Popover>
  );
}
