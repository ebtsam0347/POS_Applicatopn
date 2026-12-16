import { useEffect } from 'react';
import { App, Button, Card, Col, Form, Input, InputNumber, Row, Select, Switch } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { http } from '@/lib/http';
import { errorMessage, formErrors } from '@/lib/api-error';
import { PageHeader } from '@/components/PageHeader';

type Values = {
  shopName: string;
  shopPhone: string;
  shopAddress: string;
  receiptFooter: string;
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
  const qc = useQueryClient();
  const [form] = Form.useForm<Values>();
  const settings = useQuery({ queryKey: ['settings'], queryFn: () => http.get<Record<string, string>>('/settings') });

  useEffect(() => {
    const s = settings.data;
    if (!s) return;
    form.setFieldsValue({
      shopName: s[KEYS.shopName] ?? '',
      shopPhone: s[KEYS.shopPhone] ?? '',
      shopAddress: s[KEYS.shopAddress] ?? '',
      receiptFooter: s[KEYS.receiptFooter] ?? '',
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
      return http.put<Record<string, string>>('/settings', body);
    },
    onSuccess: (data) => {
      qc.setQueryData(['settings'], data);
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
          <Col xs={24} lg={12}>
            <Card title="Shop and receipt">
              <Form.Item name="shopName" label="Shop name" rules={[{ required: true, message: 'Required' }]}><Input /></Form.Item>
              <Form.Item name="shopPhone" label="Phone"><Input /></Form.Item>
              <Form.Item name="shopAddress" label="Address"><Input.TextArea rows={2} /></Form.Item>
              <Form.Item name="receiptFooter" label="Receipt footer"><Input.TextArea rows={3} maxLength={500} showCount /></Form.Item>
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
