import { useState, type ReactNode } from 'react';
import { Button, Input, Modal, Typography } from 'antd';
import { amount, dateTime } from '@/lib/format';
import type { Invoice } from './api';

/** Pakistani mobile number in the form wa.me wants (92XXXXXXXXXX), or null. */
export function waNumber(phone: string | null | undefined): string | null {
  if (!phone) return null;
  let d = phone.replace(/\D/g, '');
  if (d.startsWith('0092')) d = d.slice(2);
  if (d.startsWith('03') && d.length === 11) d = '92' + d.slice(1);
  if (d.startsWith('3') && d.length === 10) d = '92' + d;
  return /^92\d{10}$/.test(d) ? d : null;
}

/** The receipt as a short WhatsApp message. */
export function receiptText(inv: Invoice): string {
  const out: string[] = [];
  out.push(`*${inv.shop.name}*`);
  out.push(`Bill ${inv.invoiceNo} · ${dateTime(inv.soldAt)}`);
  out.push('');
  for (const l of inv.lines) out.push(`${l.qty} × ${l.label} — Rs ${amount(l.lineTotal, false)}`);
  out.push('');
  if (inv.discount > 0) out.push(`Discount: Rs ${amount(inv.discount, false)}`);
  out.push(`*Total: Rs ${amount(inv.total, false)}*`);
  for (const p of inv.payments) out.push(`${p.methodName}: Rs ${amount(p.amount, false)}`);
  if (inv.changeDue > 0) out.push(`Change: Rs ${amount(inv.changeDue, false)}`);
  if (inv.loyalty && (inv.loyalty.earned > 0 || inv.loyalty.redeemed > 0)) {
    out.push('');
    if (inv.loyalty.earned > 0) out.push(`Points earned: ${inv.loyalty.earned}`);
    out.push(`Points balance: ${inv.loyalty.balance}`);
  }
  if (inv.shop.footer) { out.push(''); out.push(inv.shop.footer); }
  return out.join('\n');
}

/**
 * Opens WhatsApp (app or web) with the receipt typed out for the customer's number.
 * Nothing is sent until the cashier presses send in WhatsApp.
 */
export function WhatsAppButton({ invoice, icon }: { invoice: Invoice; icon?: ReactNode }) {
  const [asking, setAsking] = useState(false);
  const [phone, setPhone] = useState('');
  const open = (number: string) => {
    window.open(`https://wa.me/${number}?text=${encodeURIComponent(receiptText(invoice))}`, '_blank', 'noopener');
  };
  const known = waNumber(invoice.customerPhone);
  const typed = waNumber(phone);
  return (
    <>
      <Button icon={icon} onClick={() => (known ? open(known) : setAsking(true))}>WhatsApp</Button>
      <Modal open={asking} title="Send the receipt on WhatsApp" okText="Open WhatsApp" okButtonProps={{ disabled: !typed }}
        onOk={() => { if (typed) { open(typed); setAsking(false); setPhone(''); } }}
        onCancel={() => { setAsking(false); setPhone(''); }} destroyOnHidden width={380}>
        <Typography.Paragraph type="secondary">The customer's mobile number. WhatsApp opens with the receipt typed in; press send there.</Typography.Paragraph>
        <Input autoFocus size="large" placeholder="03xx xxxxxxx" value={phone} onChange={(e) => setPhone(e.target.value)}
          status={phone && !typed ? 'error' : undefined} onPressEnter={() => { if (typed) { open(typed); setAsking(false); setPhone(''); } }} />
      </Modal>
    </>
  );
}
