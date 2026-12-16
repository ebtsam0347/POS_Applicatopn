import { useEffect, useMemo, useState } from 'react';
import { App, Button, Card, Col, Flex, Form, Input, InputNumber, Row, Select, Switch, Upload, theme, type FormInstance } from 'antd';
import { ImagePlus, Trash2 } from 'lucide-react';
import { shrinkLogo } from '@/lib/branding';
import { ReceiptPaper } from '@/pages/sales/Receipt';
import type { Invoice } from '@/pages/sales/api';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { http } from '@/lib/http';
import { errorMessage, formErrors } from '@/lib/api-error';
import { PageHeader } from '@/components/PageHeader';

type Values = {
  shopName: string;
  shopPhone: string;
  shopAddress: string;
  receiptFooter: string;
  tagline: string;
  taxNo: string;
  website: string;
  social: string;
  policy: string;
  maxDiscount: number;
  allowNegative: boolean;
  autoLock: number;
  yearStart: number;
  loyaltyOn: boolean;
  pointsPer100: number;
  pointValue: number;
  minRedeem: number;
};

const KEYS: Record<keyof Values, string> = {
  shopName: 'shop.name',
  shopPhone: 'shop.phone',
  shopAddress: 'shop.address',
  receiptFooter: 'receipt.footer',
  tagline: 'shop.tagline',
  taxNo: 'shop.tax-no',
  website: 'shop.website',
  social: 'shop.social',
  policy: 'receipt.policy',
  maxDiscount: 'sales.cashier-max-discount-percent',
  allowNegative: 'inventory.allow-negative-stock',
  autoLock: 'security.auto-lock-minutes',
  yearStart: 'accounting.year-start-month',
  loyaltyOn: 'loyalty.enabled',
  pointsPer100: 'loyalty.points-per-100',
  pointValue: 'loyalty.point-value',
  minRedeem: 'loyalty.min-redeem',
};

const MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October',
  'November', 'December'];

export function SettingsPage() {
  const { message } = App.useApp();
  const { token } = theme.useToken();
  const qc = useQueryClient();
  const [form] = Form.useForm<Values>();
  const settings = useQuery({ queryKey: ['settings'], queryFn: () => http.get<Record<string, string>>('/settings') });
  const [logo, setLogo] = useState<string | null>(null);
  const shownLogo = logo ?? settings.data?.['shop.logo'] ?? '';

  useEffect(() => {
    const s = settings.data;
    if (!s) return;
    form.setFieldsValue({
      shopName: s[KEYS.shopName] ?? '',
      shopPhone: s[KEYS.shopPhone] ?? '',
      shopAddress: s[KEYS.shopAddress] ?? '',
      receiptFooter: s[KEYS.receiptFooter] ?? '',
      tagline: s[KEYS.tagline] ?? '',
      taxNo: s[KEYS.taxNo] ?? '',
      website: s[KEYS.website] ?? '',
      social: s[KEYS.social] ?? '',
      policy: s[KEYS.policy] ?? '',
      maxDiscount: Number(s[KEYS.maxDiscount] ?? 10),
      allowNegative: s[KEYS.allowNegative] === 'true',
      autoLock: Number(s[KEYS.autoLock] ?? 10),
      yearStart: Number(s[KEYS.yearStart] ?? 7),
      loyaltyOn: s[KEYS.loyaltyOn] === 'true',
      pointsPer100: Number(s[KEYS.pointsPer100] ?? 1),
      pointValue: Number(s[KEYS.pointValue] ?? 1),
      minRedeem: Number(s[KEYS.minRedeem] ?? 100),
    });
  }, [settings.data, form]);

  const save = useMutation({
    mutationFn: (v: Values) => {
      const body: Record<string, string> = {};
      (Object.keys(KEYS) as (keyof Values)[]).forEach((k) => {
        body[KEYS[k]] = String(v[k] ?? '');
      });
      if (logo !== null) body['shop.logo'] = logo;
      return http.put<Record<string, string>>('/settings', body);
    },
    onSuccess: (data) => {
      qc.setQueryData(['settings'], data);
      setLogo(null);
      message.success('Settings saved');
    },
    onError: (err) => {
      const fields = formErrors(err).map((f) => ({
        ...f, name: (Object.keys(KEYS) as (keyof Values)[]).find((k) => KEYS[k] === f.name) ?? f.name,
      }));
      if (fields.length) form.setFields(fields as never);
      else message.error(errorMessage(err));
    },
  });

  return (
    <>
      <PageHeader title="Shop settings" actions={
        <Button type="primary" loading={save.isPending} onClick={() => form.submit()}>Save changes</Button>
      } />
      <Form form={form} layout="vertical" requiredMark={false} onFinish={(v) => save.mutate(v)} disabled={settings.isLoading}>
        <Row gutter={[16, 16]}>
          <Col xs={24} xl={14}>
            <Card title="Shop and brand">
              <Form.Item label="Logo" extra="PNG or JPG, ideally on a white or clear background. It shows in the sidebar, the till, bills and printed reports.">
                <Flex align="center" gap={16} wrap>
                  <div style={{
                    width: 168, height: 84, borderRadius: 12, display: 'grid', placeItems: 'center', padding: 10, boxSizing: 'border-box',
                    background: '#fff', border: `1px dashed ${token.colorBorder}`,
                  }}>
                    {shownLogo
                      ? <img src={shownLogo} alt="Shop logo" style={{ maxWidth: '100%', maxHeight: '100%', objectFit: 'contain' }} />
                      : <span style={{ color: token.colorTextTertiary, fontSize: 12 }}>No logo yet</span>}
                  </div>
                  <Flex vertical gap={8}>
                    <Upload accept="image/png,image/jpeg,image/webp" showUploadList={false} beforeUpload={(file) => {
                      shrinkLogo(file).then(setLogo).catch((e: Error) => message.error(e.message));
                      return false;
                    }}>
                      <Button icon={<ImagePlus size={16} />}>{shownLogo ? 'Change logo' : 'Upload logo'}</Button>
                    </Upload>
                    {shownLogo && <Button type="text" danger icon={<Trash2 size={16} />} onClick={() => setLogo('')}>Remove</Button>}
                  </Flex>
                </Flex>
              </Form.Item>
              <Row gutter={16}>
                <Col xs={24} md={12}>
                  <Form.Item name="shopName" label="Shop name" rules={[{ required: true, message: 'Required' }]}><Input /></Form.Item>
                </Col>
                <Col xs={24} md={12}>
                  <Form.Item name="tagline" label="Tagline" extra="One short line under the name, e.g. what you sell.">
                    <Input maxLength={80} placeholder="Streetwear for everyday" />
                  </Form.Item>
                </Col>
                <Col xs={24} md={12}><Form.Item name="shopPhone" label="Phone"><Input /></Form.Item></Col>
                <Col xs={24} md={12}>
                  <Form.Item name="taxNo" label="NTN / tax number" extra="Printed on bills when filled in."><Input maxLength={40} /></Form.Item>
                </Col>
                <Col xs={24}><Form.Item name="shopAddress" label="Address"><Input.TextArea rows={2} /></Form.Item></Col>
                <Col xs={24} md={12}><Form.Item name="website" label="Website"><Input maxLength={100} placeholder="urbangridpk.com" /></Form.Item></Col>
                <Col xs={24} md={12}><Form.Item name="social" label="Instagram / Facebook"><Input maxLength={100} placeholder="@urbangridpk" /></Form.Item></Col>
                <Col xs={24}>
                  <Form.Item name="policy" label="Exchange and return policy" extra="Printed small above the barcode.">
                    <Input.TextArea rows={2} maxLength={500} showCount placeholder="Exchange within 7 days with this bill. Sale items are final." />
                  </Form.Item>
                </Col>
                <Col xs={24}>
                  <Form.Item name="receiptFooter" label="Thank-you line" extra="The last line of every bill.">
                    <Input.TextArea rows={2} maxLength={500} showCount placeholder="Thank you for shopping with us!" />
                  </Form.Item>
                </Col>
              </Row>
            </Card>
          </Col>
          <Col xs={24} xl={10}>
            <Card title="Bill preview" extra={<span style={{ fontSize: 12, color: token.colorTextTertiary }}>80 mm thermal paper</span>}
              style={{ position: 'sticky', top: 80 }}>
              <ReceiptPreview form={form} logo={shownLogo} />
            </Card>
          </Col>
          <Col xs={24} lg={12}>
            <Card title="Rules">
              <Form.Item name="maxDiscount" label="Highest discount a cashier can give alone"
                extra="Above this, a manager approves at the till.">
                <InputNumber min={0} max={100} addonAfter="%" style={{ width: 160 }} />
              </Form.Item>
              <Form.Item name="allowNegative" label="Allow selling more than the stock shows" valuePropName="checked"
                extra="Keep this off so stock and cost stay correct.">
                <Switch />
              </Form.Item>
              <Form.Item name="autoLock" label="Lock an idle till screen after"
                extra="The same user unlocks with their password.">
                <InputNumber min={1} max={120} addonAfter="minutes" style={{ width: 200 }} />
              </Form.Item>
              <Form.Item name="yearStart" label="Financial year starts in"
                extra="Pakistan's tax year starts in July. Change it before the first year-end close.">
                <Select style={{ width: 200 }} options={MONTHS.map((m, i) => ({ value: i + 1, label: m }))} />
              </Form.Item>
            </Card>
          </Col>
          <Col xs={24} lg={12}>
            <Card title="Loyalty points">
              <Form.Item name="loyaltyOn" label="Give customers points" valuePropName="checked"
                extra="Points are earned on bills with a customer picked, and spent at the till as a discount.">
                <Switch />
              </Form.Item>
              <Form.Item name="pointsPer100" label="Points for every Rs 100 of a bill">
                <InputNumber min={1} max={100} style={{ width: 160 }} />
              </Form.Item>
              <Form.Item name="pointValue" label="One point is worth">
                <InputNumber min={1} max={100} addonBefore="Rs" style={{ width: 160 }} />
              </Form.Item>
              <Form.Item name="minRedeem" label="Fewest points that can be used at once">
                <InputNumber min={1} max={100000} style={{ width: 160 }} />
              </Form.Item>
            </Card>
          </Col>
        </Row>
      </Form>
    </>
  );
}

/** The bill as it will print, filled with a sample sale and the details typed above (before saving). */
function ReceiptPreview({ form, logo }: { form: FormInstance<Values>; logo: string }) {
  const v = Form.useWatch([], form) as Partial<Values> | undefined;
  const invoice = useMemo<Invoice>(() => ({
    id: 0, invoiceNo: 'MAIN-INV-000123', branchId: 1, branchName: 'Main Branch', shiftId: 1, invoiceDate: '', soldAt: new Date().toISOString(),
    cashier: 'Ali', customerId: 1, customerName: 'Sara Khan', customerPhone: '0300 1234567', salesmanId: null, salesmanName: 'Usman',
    status: 'POSTED', gross: 9500, discount: 950, roundOff: 0, total: 8550, tendered: 10000, changeDue: 1450,
    discountApprovedBy: null, notes: null, journalEntryId: null,
    lines: [
      { id: 1, lineNo: 1, variantId: 1, sku: 'UG-BJ-01-BLA-M', barcode: '', label: 'Premium Full-Zip Bomber Jacket — Black / M', qty: 1, unitPrice: 7000, discount: 700, lineTotal: 6300, returnedQty: 0 },
      { id: 2, lineNo: 2, variantId: 2, sku: 'UG-TS-04-WHI-L', barcode: '', label: 'Oversized Graphic Tee — White / L', qty: 1, unitPrice: 2500, discount: 250, lineTotal: 2250, returnedQty: 0 },
    ],
    payments: [{ methodCode: 'CASH', methodName: 'Cash', kind: 'CASH', amount: 8550, reference: null }],
    shop: {
      name: v?.shopName || 'Your shop', phone: v?.shopPhone ?? '', address: v?.shopAddress ?? '', footer: v?.receiptFooter ?? '',
      tagline: v?.tagline ?? '', taxNo: v?.taxNo ?? '', website: v?.website ?? '', social: v?.social ?? '', policy: v?.policy ?? '',
    },
    voidedAt: null, voidedBy: null, voidReason: null, returns: [], shiftOpen: true,
    loyalty: v?.loyaltyOn ? { earned: 85, redeemed: 0, balance: 320 } : null,
  }), [v]);
  return <div className="receipt-preview"><ReceiptPaper invoice={invoice} logo={logo} /></div>;
}
