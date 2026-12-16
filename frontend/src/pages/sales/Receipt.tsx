import { useMemo, type ReactNode } from 'react';
import bwipjs from 'bwip-js/browser';
import { amount, dateTime } from '@/lib/format';
import { useBranding } from '@/lib/branding';
import type { Invoice, SaleReturn, Shop } from './api';

/**
 * 80 mm thermal receipt. Rendered off-screen in `.receipt-sheet`; printReceipt()
 * shows only this sheet on paper (see styles/pos.css, named page "receipt").
 */
export function Receipt({ invoice }: { invoice: Invoice }) {
  const { logo } = useBranding();
  return (
    <div className="receipt-sheet" aria-hidden>
      <ReceiptPaper invoice={invoice} logo={logo} />
    </div>
  );
}

/** The bill as it comes out of the printer; also shown on screen as the settings preview. */
export function ReceiptPaper({ invoice: inv, logo }: { invoice: Invoice; logo?: string }) {
  const barcode = useCode128(inv.invoiceNo);
  const pieces = inv.lines.reduce((s, l) => s + l.qty, 0);
  // inv.discount is every discount on the bill (item, bill and points), already shared out over the lines.
  const saved = round2(inv.discount);
  const cashIn = inv.tendered - nonCash(inv);

  return (
    <div className="receipt">
      <Letterhead shop={inv.shop} logo={logo} />
      <div className="band">Sale receipt</div>
      <div className="meta">
        <Pair k="Bill no" v={<strong>{inv.invoiceNo}</strong>} />
        <Pair k="Date" v={dateTime(inv.soldAt)} />
        <Pair k="Cashier" v={inv.cashier} />
        {inv.salesmanName && <Pair k="Salesman" v={inv.salesmanName} />}
        {inv.customerName && <Pair k="Customer" v={`${inv.customerName}${inv.customerPhone ? ` · ${inv.customerPhone}` : ''}`} />}
      </div>

      <div className="items-head"><span>Item · Qty × Rate</span><span>Amount</span></div>
      {inv.lines.map((l, i) => {
        const [name, options] = splitLabel(l.label);
        return (
          <div key={l.lineNo} className="item">
            <div className="item-name"><span className="n">{i + 1}.</span> {name}</div>
            <div className="item-sub">{options}{options && l.sku ? '  ·  ' : ''}{l.sku}</div>
            <div className="item-row">
              <span>{l.qty} × {amount(l.unitPrice, false)}</span>
              <span className="amt">{amount(l.qty * l.unitPrice, false)}</span>
            </div>
          </div>
        );
      })}

      <div className="totals">
        <Pair k={`Subtotal (${pieces} pc${pieces === 1 ? '' : 's'})`} v={amount(inv.gross, false)} />
        {inv.discount > 0 && <Pair k={`Discount${pct(inv.discount, inv.gross)}`} v={`−${amount(inv.discount, false)}`} />}
        {inv.roundOff !== 0 && <Pair k="Rounding" v={`${inv.roundOff > 0 ? '+' : '−'}${amount(Math.abs(inv.roundOff), false)}`} />}
      </div>
      <div className="grand"><span>Total</span><span>Rs {amount(inv.total, false)}</span></div>

      <div className="pays">
        {inv.payments.map((p, i) => (
          <Pair key={i} k={`Paid by ${p.methodName}${p.reference ? ` (${p.reference})` : ''}`} v={amount(p.amount, false)} />
        ))}
        {inv.changeDue > 0 && (
          <>
            <Pair k="Cash received" v={amount(cashIn, false)} />
            <Pair k={<strong>Change returned</strong>} v={<strong>{amount(inv.changeDue, false)}</strong>} />
          </>
        )}
      </div>

      {saved > 0 && <div className="saved">You saved Rs {amount(saved, false)} today</div>}

      {inv.loyalty && (inv.loyalty.earned > 0 || inv.loyalty.redeemed > 0) && (
        <div className="points">
          <div className="points-title">Loyalty points</div>
          {inv.loyalty.redeemed > 0 && <Pair k="Used on this bill" v={inv.loyalty.redeemed} />}
          {inv.loyalty.earned > 0 && <Pair k="Earned on this bill" v={`+${inv.loyalty.earned}`} />}
          <Pair k={<strong>Your balance</strong>} v={<strong>{inv.loyalty.balance}</strong>} />
        </div>
      )}

      <Closing shop={inv.shop} barcode={barcode} code={inv.invoiceNo} />
    </div>
  );
}

const REFUND_LABEL: Record<string, string> = { CASH: 'Cash refunded', STORE_CREDIT: 'Credit note issued', ACCOUNT: 'Taken off account' };

/** 80 mm return slip: what came back and how it was refunded (credit note number to keep). */
export function ReturnSlip({ ret }: { ret: SaleReturn }) {
  const { logo } = useBranding();
  const barcode = useCode128(ret.creditNoteNo ?? ret.returnNo);
  return (
    <div className="receipt-sheet" aria-hidden>
      <div className="receipt">
        <Letterhead shop={ret.shop} logo={logo} />
        <div className="band">Return slip</div>
        <div className="meta">
          <Pair k="Return no" v={<strong>{ret.returnNo}</strong>} />
          <Pair k="Against bill" v={ret.invoiceNo} />
          <Pair k="Date" v={dateTime(ret.returnedAt)} />
          <Pair k="Cashier" v={ret.cashier} />
          {ret.customerName && <Pair k="Customer" v={ret.customerName} />}
        </div>
        <div className="items-head"><span>Item returned · Qty × Rate</span><span>Amount</span></div>
        {ret.lines.map((l, i) => {
          const [name, options] = splitLabel(l.label);
          return (
            <div key={l.lineNo} className="item">
              <div className="item-name"><span className="n">{i + 1}.</span> {name}</div>
              <div className="item-sub">{options}{options && l.sku ? '  ·  ' : ''}{l.sku}</div>
              <div className="item-row">
                <span>{l.qty} × {amount(l.unitPrice, false)}</span>
                <span className="amt">{amount(l.lineTotal, false)}</span>
              </div>
            </div>
          );
        })}
        <div className="grand"><span>{REFUND_LABEL[ret.refundMethod]}</span><span>Rs {amount(ret.total, false)}</span></div>
        {ret.creditNoteNo && (
          <div className="note-box">
            <div className="note-title">Credit note</div>
            <div className="note-no">{ret.creditNoteNo}</div>
            <div>Worth Rs {amount(ret.total, false)}. Spend it on your next purchase; keep this slip safe.</div>
          </div>
        )}
        <div className="meta" style={{ marginTop: '2mm' }}><Pair k="Reason" v={ret.reason} /></div>
        <Closing shop={ret.shop} barcode={barcode} code={ret.creditNoteNo ?? ret.returnNo} />
      </div>
    </div>
  );
}

/** Logo, name and the shop's contact lines, centred at the top of every slip. */
function Letterhead({ shop, logo }: { shop: Shop; logo?: string }) {
  const contact = [shop.phone && `Ph ${shop.phone}`, shop.taxNo && `NTN ${shop.taxNo}`].filter(Boolean).join('  ·  ');
  return (
    <div className="head">
      {logo && <img className="logo" src={logo} alt="" />}
      <div className="shop">{shop.name}</div>
      {shop.tagline && <div className="tagline">{shop.tagline}</div>}
      {shop.address && <div className="addr">{shop.address}</div>}
      {contact && <div className="addr">{contact}</div>}
    </div>
  );
}

/** Return policy, barcode, thanks and where to find the shop online. */
function Closing({ shop, barcode, code }: { shop: Shop; barcode: string; code: string }) {
  const online = [shop.website, shop.social].filter(Boolean).join('  ·  ');
  return (
    <div className="close">
      {shop.policy && <div className="policy">{shop.policy}</div>}
      {barcode && <div className="code" dangerouslySetInnerHTML={{ __html: barcode }} />}
      <div className="code-no">{code}</div>
      <div className="thanks">{shop.footer || 'Thank you for shopping with us!'}</div>
      {online && <div className="online">{online}</div>}
    </div>
  );
}

function Pair({ k, v }: { k: ReactNode; v: ReactNode }) {
  return <div className="pair"><span>{k}</span><span>{v}</span></div>;
}

function useCode128(text: string): string {
  return useMemo(() => {
    try {
      return bwipjs.toSVG({ bcid: 'code128', text, height: 9, includetext: false });
    } catch {
      return '';
    }
  }, [text]);
}

/** "Product — Black / M" → ["Product", "Black / M"]. */
function splitLabel(label: string): [string, string] {
  const i = label.indexOf(' — ');
  return i < 0 ? [label, ''] : [label.slice(0, i), label.slice(i + 3)];
}

function pct(part: number, whole: number): string {
  if (!whole) return '';
  const p = (part / whole) * 100;
  return Math.abs(p - Math.round(p)) < 0.05 ? ` (${Math.round(p)}%)` : '';
}

function round2(n: number): number {
  return Math.round(n * 100) / 100;
}

function nonCash(inv: Invoice): number {
  return inv.payments.filter((p) => p.kind !== 'CASH').reduce((s, p) => s + p.amount, 0);
}

/** Print only the receipt sheet, then restore normal printing. */
export function printReceipt() {
  document.body.dataset.print = 'receipt';
  const done = () => {
    delete document.body.dataset.print;
    window.removeEventListener('afterprint', done);
  };
  window.addEventListener('afterprint', done);
  window.print();
}
