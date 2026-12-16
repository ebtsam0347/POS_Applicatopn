import { useEffect, useMemo, useState, type ReactNode } from 'react';
import { Alert, App, Button, Flex, Input, Modal, Spin, theme } from 'antd';
import { Download, MessageCircle, Phone, Send, Share2, Type } from 'lucide-react';
import { amount, dateTime } from '@/lib/format';
import { useBranding } from '@/lib/branding';
import { receiptImage } from './receiptImage';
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

/** The short message that goes with the bill picture. */
function shortText(inv: Invoice): string {
  return `Assalam o Alaikum${inv.customerName ? ` ${inv.customerName}` : ''}! Here is your bill ${inv.invoiceNo} from ${inv.shop.name}. `
    + `Total Rs ${amount(inv.total, false)}. Thank you for shopping with us!`;
}

/**
 * Sends the bill on WhatsApp as a picture of the printed slip. Where the browser can share
 * files (phones, tablets, Windows with WhatsApp installed) it goes through the share sheet;
 * on any computer the picture is copied, the customer's chat opens, and the cashier pastes
 * it (Ctrl+V) and presses send. Nothing is sent without the cashier pressing send.
 */
export function WhatsAppButton({ invoice, icon }: { invoice: Invoice; icon?: ReactNode }) {
  const { message } = App.useApp();
  const { token } = theme.useToken();
  const { logo } = useBranding();
  const [openModal, setOpenModal] = useState(false);
  const [phone, setPhone] = useState('');
  const [blob, setBlob] = useState<Blob | null>(null);
  const [failed, setFailed] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);
  const preview = useMemo(() => (blob ? URL.createObjectURL(blob) : ''), [blob]);
  useEffect(() => () => { if (preview) URL.revokeObjectURL(preview); }, [preview]);

  useEffect(() => {
    if (!openModal) return;
    let live = true;
    setBlob(null);
    setFailed(null);
    receiptImage(invoice, logo).then((b) => { if (live) setBlob(b); }).catch((e: Error) => { if (live) setFailed(e.message); });
    return () => { live = false; };
  }, [openModal, invoice, logo]);

  const fileName = `${invoice.invoiceNo}.png`;
  const file = blob ? new File([blob], fileName, { type: 'image/png' }) : null;
  const canShare = !!file && typeof navigator.canShare === 'function' && navigator.canShare({ files: [file] });
  const number = waNumber(phone);

  const start = () => {
    setPhone(invoice.customerPhone ?? '');
    setCopied(false);
    setOpenModal(true);
  };
  const share = async () => {
    if (!file) return;
    try {
      await navigator.share({ files: [file], title: `Bill ${invoice.invoiceNo}`, text: shortText(invoice) });
    } catch (e) {
      if ((e as Error).name !== 'AbortError') message.error('Could not open the share window. Use "Copy and open chat" instead.');
    }
  };
  const copyAndOpen = async () => {
    if (!blob || !number) return;
    try {
      await navigator.clipboard.write([new ClipboardItem({ 'image/png': blob })]);
      setCopied(true);
    } catch {
      message.warning('Could not copy the picture here. Download it and attach it in WhatsApp.');
    }
    window.open(`https://wa.me/${number}?text=${encodeURIComponent(shortText(invoice))}`, '_blank', 'noopener');
  };
  const asText = () => {
    if (!number) return;
    window.open(`https://wa.me/${number}?text=${encodeURIComponent(receiptText(invoice))}`, '_blank', 'noopener');
  };

  return (
    <>
      <Button icon={icon} onClick={start}>WhatsApp</Button>
      <Modal open={openModal} onCancel={() => setOpenModal(false)} footer={null} width={720} destroyOnHidden
        title={<Flex align="center" gap={10}>
          <span style={{ width: 30, height: 30, borderRadius: 8, display: 'grid', placeItems: 'center', color: '#fff', background: '#1FA855' }}>
            <MessageCircle size={17} />
          </span>
          Send bill {invoice.invoiceNo} on WhatsApp
        </Flex>}>
        <div style={{ display: 'grid', gridTemplateColumns: 'minmax(0, 260px) minmax(0, 1fr)', gap: 20, alignItems: 'start' }}>
          <div style={{ borderRadius: 12, background: token.colorFillTertiary, padding: 12, maxHeight: 460, overflow: 'auto' }}>
            {preview ? <img src={preview} alt={`Bill ${invoice.invoiceNo}`} style={{ width: '100%', display: 'block', borderRadius: 4,
              boxShadow: '0 1px 2px rgba(0,0,0,0.08), 0 6px 18px rgba(0,0,0,0.08)' }} />
              : failed ? <Alert type="error" showIcon title={failed} />
                : <Flex vertical align="center" gap={8} style={{ padding: '60px 0', color: token.colorTextTertiary }}><Spin />Making the bill picture…</Flex>}
          </div>
          <Flex vertical gap={14}>
            <div>
              <div style={{ fontSize: 13, fontWeight: 600, marginBottom: 6 }}>Customer's WhatsApp number</div>
              <Input size="large" prefix={<Phone size={16} />} placeholder="03xx xxxxxxx" value={phone} inputMode="tel"
                onChange={(e) => { setPhone(e.target.value); setCopied(false); }} status={phone && !number ? 'error' : undefined} />
              {phone && !number && <div style={{ fontSize: 12, color: token.colorErrorText, marginTop: 4 }}>Enter an 11-digit mobile number, e.g. 0300 1234567.</div>}
            </div>

            <Button type="primary" size="large" icon={<Send size={17} />} disabled={!blob || !number} onClick={() => void copyAndOpen()}
              style={{ background: blob && number ? '#1FA855' : undefined, borderColor: blob && number ? '#1FA855' : undefined, height: 48 }}>
              Copy bill and open chat
            </Button>
            {copied ? (
              <Alert type="success" showIcon title="Bill picture copied"
                description={<>In the WhatsApp chat press <Kbd>Ctrl</Kbd> + <Kbd>V</Kbd> to paste it, then press <Kbd>Enter</Kbd> to send.</>} />
            ) : (
              <div style={{ fontSize: 12.5, color: token.colorTextSecondary, lineHeight: 1.5 }}>
                The customer's chat opens with a short message. Paste the bill picture with Ctrl + V and press send.
              </div>
            )}

            <Flex gap={8} wrap>
              {canShare && <Button icon={<Share2 size={16} />} onClick={() => void share()}>Share…</Button>}
              <Button icon={<Download size={16} />} disabled={!preview} href={preview || undefined} download={fileName}>Download picture</Button>
              <Button type="text" icon={<Type size={16} />} disabled={!number} onClick={asText}>Send as text</Button>
            </Flex>
          </Flex>
        </div>
      </Modal>
    </>
  );
}

function Kbd({ children }: { children: ReactNode }) {
  return <kbd style={{ padding: '0 6px', borderRadius: 4, border: '1px solid rgba(0,0,0,0.15)', background: '#fff', fontSize: 12 }}>{children}</kbd>;
}
