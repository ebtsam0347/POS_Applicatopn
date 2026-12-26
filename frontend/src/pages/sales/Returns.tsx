import { useMemo, useState } from 'react';
import { Alert, App, Button, Drawer, Flex, Input, InputNumber, Modal, Segmented, Table, Typography, theme as antdTheme } from 'antd';
import { useQueryClient } from '@tanstack/react-query';
import { Ban, Printer, Undo2 } from 'lucide-react';
import { ApiError, errorMessage } from '@/lib/api-error';
import { amount, rupees } from '@/lib/format';
import { ManagerApproval } from './ManagerApproval';
import { ReturnSlip, printReceipt } from './Receipt';
import { salesApi, type Invoice, type RefundMethod, type SaleReturn } from './api';

const { useToken } = antdTheme;
const newKey = () => (crypto.randomUUID ? crypto.randomUUID() : `${Date.now()}-${Math.random()}`);

/**
 * Take back pieces of a bill. Shows what can still come back per line, what the
 * customer gets back (their share of the bill's discounts), and how to refund.
 */
export function ReturnDrawer({ invoice, open, onClose, onDone }: {
  invoice: Invoice; open: boolean; onClose: () => void; onDone: (r: SaleReturn) => void;
}) {
  const { token } = useToken();
  const qc = useQueryClient();
  const [qty, setQty] = useState<Record<number, number>>({});
  const [method, setMethod] = useState<RefundMethod>(
    invoice.payments.some((p) => p.kind === 'CREDIT') ? 'ACCOUNT' : 'STORE_CREDIT');
  const [reason, setReason] = useState('');
  const [key] = useState(newKey);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [approval, setApproval] = useState<string | null>(null);

  const rows = invoice.lines.map((l) => ({ ...l, left: l.qty - l.returnedQty }));
  const chosen = rows.filter((r) => (qty[r.id] ?? 0) > 0);
  const refund = useMemo(() => chosen.reduce((s, r) => {
    const q = qty[r.id] ?? 0;
    return s + (q === r.left
      ? r.lineTotal - (r.lineTotal * r.returnedQty) / r.qty
      : (r.lineTotal * q) / r.qty);
  }, 0), [chosen, qty]);

  const submit = async (overrideToken?: string) => {
    setBusy(true);
    setError(null);
    try {
      const r = await salesApi.returnItems({
        idempotencyKey: key, invoiceId: invoice.id, refundMethod: method, reason: reason.trim(), overrideToken,
        lines: chosen.map((c) => ({ invoiceLineId: c.id, qty: qty[c.id]! })),
      });
      void qc.invalidateQueries({ queryKey: ['invoice', invoice.id] });
      void qc.invalidateQueries({ queryKey: ['invoices'] });
      void qc.invalidateQueries({ queryKey: ['shift-summary'] });
      onDone(r);
    } catch (e) {
      if (e instanceof ApiError && e.code === 'RETURN_NEEDS_APPROVAL') setApproval(e.message);
      else setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Drawer open={open} onClose={onClose} size={620} title={`Return from bill ${invoice.invoiceNo}`}
      footer={
        <Flex justify="space-between" align="center">
          <Typography.Text>Refund <strong style={{ fontSize: 18 }}>{rupees(Math.round(refund * 100) / 100)}</strong></Typography.Text>
          <Button type="primary" icon={<Undo2 size={16} />} loading={busy} disabled={!chosen.length || !reason.trim()}
            onClick={() => void submit()}>Take back</Button>
        </Flex>
      }>
      <Flex vertical gap={16}>
        {error && <Alert type="error" showIcon title={error} />}
        <Table size="small" rowKey="id" pagination={false} dataSource={rows} columns={[
          { title: 'Item', dataIndex: 'label', render: (v: string, r) => <>{v}<br /><Typography.Text type="secondary" style={{ fontSize: 12 }}>{r.sku} · paid {amount(r.lineTotal, false)} for {r.qty}</Typography.Text></> },
          { title: 'Can return', dataIndex: 'left', align: 'right' },
          {
            title: 'Bring back', key: 'qty', width: 110,
            render: (_, r) => (
              <InputNumber min={0} max={r.left} precision={0} disabled={r.left === 0} value={qty[r.id] ?? 0} style={{ width: 90 }}
                onChange={(v) => setQty((q) => ({ ...q, [r.id]: v ?? 0 }))} />
            ),
          },
        ]} />
        <div>
          <Typography.Text strong>Refund as</Typography.Text>
          <Segmented block style={{ marginTop: 8 }} value={method} onChange={(v) => setMethod(v as RefundMethod)} options={[
            { label: 'Credit note (exchange)', value: 'STORE_CREDIT' },
            { label: 'Cash from drawer', value: 'CASH' },
            ...(invoice.customerId ? [{ label: 'Off their account', value: 'ACCOUNT' }] : []),
          ]} />
          <Typography.Text type="secondary" style={{ display: 'block', marginTop: 6, fontSize: 12 }}>
            {method === 'STORE_CREDIT' ? 'A credit note is printed; the customer spends it now on the exchange or on a later visit.'
              : method === 'CASH' ? 'Paid from your drawer; it comes off the cash expected at close.'
              : `Reduces what ${invoice.customerName} owes.`}
          </Typography.Text>
        </div>
        <Input.TextArea rows={2} maxLength={300} placeholder="Reason (e.g. wrong size, faulty stitching)"
          value={reason} onChange={(e) => setReason(e.target.value)} />
        <Typography.Text type="secondary" style={{ fontSize: 12, color: token.colorTextTertiary }}>
          Pieces go back into stock at the cost they left at.
        </Typography.Text>
      </Flex>
      <ManagerApproval open={!!approval} reason={approval ?? ''} permission="sales.returns.write" action="sale.return"
        reference={invoice.invoiceNo} onCancel={() => setApproval(null)}
        onApproved={(t) => { setApproval(null); void submit(t); }} />
    </Drawer>
  );
}

/** Shown after a return: the slip to print and, for a credit note, its number. */
export function ReturnDone({ ret, onClose }: { ret: SaleReturn | null; onClose: () => void }) {
  if (!ret) return null;
  return (
    <Modal open title={`Return ${ret.returnNo} saved`} onCancel={onClose}
      footer={<Flex gap={8} justify="flex-end"><Button icon={<Printer size={16} />} onClick={() => printReceipt()}>Print slip</Button><Button type="primary" onClick={onClose}>Done</Button></Flex>}>
      <Typography.Paragraph>
        {ret.refundMethod === 'CASH' && <>Give the customer <strong>{rupees(ret.total)}</strong> from the drawer.</>}
        {ret.refundMethod === 'ACCOUNT' && <>{rupees(ret.total)} taken off {ret.customerName}'s account.</>}
        {ret.refundMethod === 'STORE_CREDIT' && <>Credit note <strong>{ret.creditNoteNo}</strong> for <strong>{rupees(ret.total)}</strong>. Use it as payment in the till (Store credit note).</>}
      </Typography.Paragraph>
      <ReturnSlip ret={ret} />
    </Modal>
  );
}

/** Void the whole bill while its shift is open. A cashier needs a manager to approve. */
export function VoidButton({ invoice, canVoid, onVoided }: { invoice: Invoice; canVoid: boolean; onVoided: (i: Invoice) => void }) {
  const { message } = App.useApp();
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false);
  const [approval, setApproval] = useState<string | null>(null);
  if (invoice.status !== 'POSTED' || !invoice.shiftOpen || invoice.returns.length > 0) return null;

  const submit = async (token?: string) => {
    if (!canVoid && !token) {
      setApproval('Voiding a bill needs a manager.');
      return;
    }
    setBusy(true);
    try {
      const i = await salesApi.voidInvoice(invoice.id, reason.trim(), token);
      message.success(`Bill ${i.invoiceNo} voided`);
      setOpen(false);
      onVoided(i);
    } catch (e) {
      if (e instanceof ApiError && e.code === 'VOID_NEEDS_APPROVAL') setApproval(e.message);
      else message.error(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <Button danger icon={<Ban size={16} />} onClick={() => setOpen(true)}>Void bill</Button>
      <Modal open={open} title={`Void bill ${invoice.invoiceNo}?`} okText="Void bill" okButtonProps={{ danger: true, disabled: !reason.trim() }}
        confirmLoading={busy} onOk={() => void submit()} onCancel={() => setOpen(false)} destroyOnHidden>
        <Typography.Paragraph type="secondary">
          The whole bill is cancelled: {rupees(invoice.total)} comes off this shift's sales and the items go back into stock.
          Give back what the customer paid.
        </Typography.Paragraph>
        <Input.TextArea autoFocus rows={2} maxLength={300} placeholder="Why? (e.g. rung up twice)" value={reason} onChange={(e) => setReason(e.target.value)} />
      </Modal>
      <ManagerApproval open={!!approval} reason={approval ?? ''} permission="sales.invoices.void" action="sale.void"
        reference={invoice.invoiceNo} onCancel={() => setApproval(null)}
        onApproved={(t) => { setApproval(null); void submit(t); }} />
    </>
  );
}
