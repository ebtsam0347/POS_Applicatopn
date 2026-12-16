import { useState } from 'react';
import { Alert, App, Button, Descriptions, Drawer, Flex, Form, Input, InputNumber, Modal, Segmented, Select, Table, Typography } from 'antd';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Banknote, LogOut } from 'lucide-react';
import { errorMessage } from '@/lib/api-error';
import { dateTime, rupees } from '@/lib/format';
import { StatusPill } from '@/components/StatusPill';
import { salesApi, type ShiftSummary, type Till } from './api';

/** Shown when the cashier has no open shift: count the float and start. */
export function OpenShiftCard({ onOpened }: { onOpened: () => void }) {
  const [cash, setCash] = useState<number | null>(null);
  const { message } = App.useApp();
  const open = useMutation({
    mutationFn: () => salesApi.openShift(cash ?? 0),
    onSuccess: (s) => { message.success(`Shift ${s.shiftNo} opened`); onOpened(); },
    onError: (e) => message.error(errorMessage(e)),
  });
  return (
    <Flex vertical gap={16} style={{ maxWidth: 420, margin: '10vh auto', padding: 32, borderRadius: 16, background: 'var(--ant-color-bg-container)', border: '1px solid var(--ant-color-border-secondary)' }}>
      <Typography.Text type="secondary" style={{ fontSize: 11, letterSpacing: '0.08em', textTransform: 'uppercase' }}>Start of day</Typography.Text>
      <Typography.Title level={3} style={{ margin: 0 }}>Open your shift</Typography.Title>
      <Typography.Text type="secondary">Count the cash in the drawer before the first sale. At the end you'll count it again.</Typography.Text>
      <InputNumber size="large" autoFocus min={0} max={9_999_999} precision={0} prefix="Rs" value={cash}
        onChange={(v) => setCash(v)} placeholder="Cash in drawer" style={{ width: '100%' }}
        onPressEnter={() => open.mutate()} />
      <Button type="primary" size="large" loading={open.isPending} onClick={() => open.mutate()}>Open shift</Button>
    </Flex>
  );
}

/** X report, cash in/out and the close (Z) for the open shift. */
export function ShiftDrawer({ till, open, onClose, onClosed, waiting = 0 }: {
  till: Till; open: boolean; onClose: () => void; onClosed: (s: ShiftSummary) => void;
  /** Sales made offline and not yet sent: the shift can't close before they are in. */
  waiting?: number;
}) {
  const shift = till.shift;
  const qc = useQueryClient();
  const { message } = App.useApp();
  const summary = useQuery({
    queryKey: ['shift-summary', shift?.id],
    queryFn: () => salesApi.summary(shift!.id),
    enabled: open && !!shift,
  });
  const [cashOpen, setCashOpen] = useState(false);
  const [closeOpen, setCloseOpen] = useState(false);
  if (!shift) return null;
  const s = summary.data;

  return (
    <Drawer open={open} onClose={onClose} size={520} title={`Shift ${shift.shiftNo}`}
      extra={<StatusPill tone="success" size="sm">Open</StatusPill>}
      footer={
        <Flex gap={8} justify="space-between">
          <Button icon={<Banknote size={16} />} onClick={() => setCashOpen(true)}>Cash in / out</Button>
          <Button danger type="primary" icon={<LogOut size={16} />} disabled={waiting > 0}
            title={waiting > 0 ? `${waiting} offline sale(s) still to send` : undefined}
            onClick={() => setCloseOpen(true)}>Close shift</Button>
        </Flex>
      }>
      {summary.isError && <Alert type="error" showIcon title={errorMessage(summary.error)} />}
      {s && <SummaryBody s={s} />}
      <CashModal till={till} open={cashOpen} onClose={() => setCashOpen(false)}
        onDone={() => { setCashOpen(false); void qc.invalidateQueries({ queryKey: ['shift-summary'] }); message.success('Saved'); }} />
      <CloseModal summary={s} open={closeOpen} onClose={() => setCloseOpen(false)}
        onClosed={(r) => { setCloseOpen(false); onClosed(r); }} />
    </Drawer>
  );
}

export function SummaryBody({ s }: { s: ShiftSummary }) {
  return (
    <Flex vertical gap={16}>
      <Descriptions size="small" column={1} bordered items={[
        { label: 'Cashier', children: s.shift.cashierName },
        { label: 'Opened', children: dateTime(s.shift.openedAt) },
        ...(s.shift.closedAt ? [{ label: 'Closed', children: `${dateTime(s.shift.closedAt)} by ${s.shift.closedBy}` }] : []),
        { label: 'Bills', children: s.bills },
        { label: 'Sales before discount', children: rupees(s.gross) },
        { label: 'Discounts', children: rupees(s.discount) },
        { label: 'Total sales', children: <strong>{rupees(s.total)}</strong> },
        ...(s.voided ? [{ label: 'Voided bills', children: s.voided }] : []),
        ...(s.returns ? [{ label: `Returns (${s.returns})`, children: `−${rupees(s.returnsTotal)}` }] : []),
        ...(s.receivedOnAccount ? [{ label: 'Paid on account by customers', children: rupees(s.receivedOnAccount) }] : []),
      ]} />
      <div>
        <Typography.Text strong>Received by</Typography.Text>
        <Table size="small" rowKey="code" pagination={false} style={{ marginTop: 8 }} dataSource={s.byMethod}
          locale={{ emptyText: 'No sales yet' }}
          columns={[{ title: 'Method', dataIndex: 'name' }, { title: 'Amount', dataIndex: 'amount', align: 'right', render: rupees }]} />
      </div>
      <Descriptions size="small" column={1} bordered title="Cash drawer" items={[
        { label: 'Opening float', children: rupees(s.shift.openingCash) },
        { label: 'Cash sales', children: rupees(s.cashSales) },
        ...(s.cashReceived ? [{ label: 'Cash from customer accounts', children: rupees(s.cashReceived) }] : []),
        ...(s.cashRefunds ? [{ label: 'Cash refunds', children: `−${rupees(s.cashRefunds)}` }] : []),
        { label: 'Cash in', children: rupees(s.cashIn) },
        { label: 'Cash out', children: `−${rupees(s.cashOut)}` },
        { label: 'Should be in drawer', children: <strong>{rupees(s.expectedCash)}</strong> },
        ...(s.shift.countedCash != null ? [
          { label: 'Counted', children: rupees(s.shift.countedCash) },
          { label: 'Difference', children: <DiffText value={s.shift.difference ?? 0} /> },
        ] : []),
      ]} />
      {s.movements.length > 0 && (
        <Table size="small" rowKey="id" pagination={false} dataSource={s.movements} columns={[
          { title: 'Time', dataIndex: 'createdAt', render: (v: string) => dateTime(v) },
          { title: 'In / out', dataIndex: 'direction', render: (v: string) => (v === 'IN' ? 'In' : 'Out') },
          { title: 'Reason', dataIndex: 'reason', render: (v: string, r) => `${v} · ${r.accountName}` },
          { title: 'Amount', dataIndex: 'amount', align: 'right', render: rupees },
        ]} />
      )}
    </Flex>
  );
}

function DiffText({ value }: { value: number }) {
  if (value === 0) return <StatusPill tone="success" size="sm">Matches</StatusPill>;
  return value < 0
    ? <StatusPill tone="error" size="sm">Short {rupees(-value)}</StatusPill>
    : <StatusPill tone="warning" size="sm">Over {rupees(value)}</StatusPill>;
}

function CashModal({ till, open, onClose, onDone }: { till: Till; open: boolean; onClose: () => void; onDone: () => void }) {
  const [form] = Form.useForm<{ direction: 'IN' | 'OUT'; amount: number; accountId: number; reason: string }>();
  const [error, setError] = useState<string | null>(null);
  const save = useMutation({
    mutationFn: async () => salesApi.cash(await form.validateFields()),
    onSuccess: () => { form.resetFields(); setError(null); onDone(); },
    onError: (e) => setError(errorMessage(e)),
  });
  return (
    <Modal open={open} title="Cash in or out of the drawer" onCancel={onClose} okText="Save" onOk={() => save.mutate()}
      confirmLoading={save.isPending} destroyOnHidden>
      {error && <Alert type="error" showIcon title={error} style={{ marginBottom: 12 }} />}
      <Form form={form} layout="vertical" requiredMark={false} initialValues={{ direction: 'OUT' }}>
        <Form.Item name="direction">
          <Segmented block options={[{ label: 'Cash out', value: 'OUT' }, { label: 'Cash in', value: 'IN' }]} />
        </Form.Item>
        <Form.Item name="amount" label="Amount" rules={[{ required: true, message: 'Enter the amount' }]}>
          <InputNumber min={1} max={9_999_999} precision={0} prefix="Rs" style={{ width: '100%' }} />
        </Form.Item>
        <Form.Item name="accountId" label="Paid to / received from" rules={[{ required: true, message: 'Pick the account' }]}
          extra="Expense for petty spending, Bank for a deposit, Owner's drawings when the owner takes cash.">
          <Select showSearch optionFilterProp="label" placeholder="Account"
            options={till.cashAccounts.map((a) => ({ value: a.id, label: `${a.code} · ${a.name}` }))} />
        </Form.Item>
        <Form.Item name="reason" label="Reason" rules={[{ required: true, message: 'Write what it was for' }]}>
          <Input maxLength={200} placeholder="e.g. Tea for staff, deposit to bank" />
        </Form.Item>
      </Form>
    </Modal>
  );
}

function CloseModal({ summary, open, onClose, onClosed }: {
  summary?: ShiftSummary; open: boolean; onClose: () => void; onClosed: (s: ShiftSummary) => void;
}) {
  const [counted, setCounted] = useState<number | null>(null);
  const [note, setNote] = useState('');
  const [error, setError] = useState<string | null>(null);
  const close = useMutation({
    mutationFn: () => salesApi.closeShift(summary!.shift.id, counted ?? 0, note || undefined),
    onSuccess: onClosed,
    onError: (e) => setError(errorMessage(e)),
  });
  const diff = summary && counted != null ? counted - summary.expectedCash : null;
  return (
    <Modal open={open} title="Close shift" onCancel={onClose} okText="Close shift" okButtonProps={{ danger: true, disabled: counted == null }}
      onOk={() => close.mutate()} confirmLoading={close.isPending} destroyOnHidden>
      <Typography.Paragraph type="secondary">
        Count every note and coin in the drawer and enter the total. Any difference is recorded as cash short or over.
      </Typography.Paragraph>
      {error && <Alert type="error" showIcon title={error} style={{ marginBottom: 12 }} />}
      <Flex vertical gap={12}>
        <InputNumber size="large" autoFocus min={0} max={99_999_999} precision={0} prefix="Rs" placeholder="Cash counted"
          value={counted} onChange={setCounted} style={{ width: '100%' }} />
        {diff != null && (
          <Typography.Text>
            Expected {rupees(summary!.expectedCash)} · <DiffText value={diff} />
          </Typography.Text>
        )}
        <Input.TextArea rows={2} maxLength={500} placeholder="Note (optional)" value={note} onChange={(e) => setNote(e.target.value)} />
      </Flex>
    </Modal>
  );
}
