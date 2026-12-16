import { useMemo } from 'react';
import bwipjs from 'bwip-js/browser';
import { amount, dateTime } from '@/lib/format';
import type { Invoice, SaleReturn } from './api';

/**
 * 80 mm thermal receipt. Rendered off-screen in `.receipt-sheet`; printReceipt()
 * shows only this sheet on paper (see styles/pos.css, named page "receipt").
 */
export function Receipt({ invoice: inv }: { invoice: Invoice }) {
  const barcode = useMemo(() => {
    try {
      return bwipjs.toSVG({ bcid: 'code128', text: inv.invoiceNo, height: 8, includetext: false });
    } catch {
      return '';
    }
  }, [inv.invoiceNo]);
  const pieces = inv.lines.reduce((s, l) => s + l.qty, 0);

  return (
    <div className="receipt-sheet" aria-hidden>
      <div className="receipt">
        <h1>{inv.shop.name}</h1>
        {inv.shop.address && <div className="c muted">{inv.shop.address}</div>}
        {inv.shop.phone && <div className="c muted">Phone {inv.shop.phone}</div>}
        <hr />
        <div className="row"><span>Bill</span><span>{inv.invoiceNo}</span></div>
        <div className="row"><span>Date</span><span>{dateTime(inv.soldAt)}</span></div>
        <div className="row"><span>Cashier</span><span>{inv.cashier}</span></div>
        {inv.salesmanName && <div className="row"><span>Salesman</span><span>{inv.salesmanName}</span></div>}
        {inv.customerName && (
          <div className="row"><span>Customer</span><span>{inv.customerName}{inv.customerPhone ? ` · ${inv.customerPhone}` : ''}</span></div>
        )}
        <hr />
        {inv.lines.map((l) => (
          <div key={l.lineNo} style={{ marginBottom: '1.5mm' }}>
            <div>{l.label}</div>
            <div className="row muted">
              <span>{l.qty} × {amount(l.unitPrice, false)}{l.discount > 0 ? `  −${amount(l.discount, false)}` : ''}</span>
              <span>{amount(l.lineTotal, false)}</span>
            </div>
          </div>
        ))}
        <hr />
        <div className="row"><span>{pieces} piece{pieces === 1 ? '' : 's'}</span><span>{amount(inv.gross, false)}</span></div>
        {inv.discount > 0 && <div className="row"><span>Discount</span><span>−{amount(inv.discount, false)}</span></div>}
        {inv.roundOff !== 0 && <div className="row"><span>Rounding</span><span>{inv.roundOff > 0 ? '+' : '−'}{amount(Math.abs(inv.roundOff), false)}</span></div>}
        <div className="row big"><span>TOTAL</span><span>Rs {amount(inv.total, false)}</span></div>
        <hr />
        {inv.payments.map((p, i) => (
          <div key={i} className="row"><span>{p.methodName}{p.reference ? ` (${p.reference})` : ''}</span><span>{amount(p.amount, false)}</span></div>
        ))}
        {inv.changeDue > 0 && (
          <>
            <div className="row"><span>Cash received</span><span>{amount(inv.tendered - nonCash(inv), false)}</span></div>
            <div className="row"><span>Change</span><span>{amount(inv.changeDue, false)}</span></div>
          </>
        )}
        {inv.loyalty && (inv.loyalty.earned > 0 || inv.loyalty.redeemed > 0) && (
          <>
            <hr />
            {inv.loyalty.redeemed > 0 && <div className="row"><span>Points used</span><span>{inv.loyalty.redeemed}</span></div>}
            {inv.loyalty.earned > 0 && <div className="row"><span>Points earned</span><span>{inv.loyalty.earned}</span></div>}
            <div className="row"><span>Points balance</span><span>{inv.loyalty.balance}</span></div>
          </>
        )}
        <hr />
        {inv.shop.footer && <div className="c">{inv.shop.footer}</div>}
        {barcode && <div dangerouslySetInnerHTML={{ __html: barcode }} />}
        <div className="c muted" style={{ fontSize: '7pt' }}>{inv.invoiceNo}</div>
      </div>
    </div>
  );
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

const REFUND_LABEL: Record<string, string> = { CASH: 'Cash refunded', STORE_CREDIT: 'Store credit note', ACCOUNT: 'Taken off account' };

/** 80 mm return slip: what came back and how it was refunded (credit note number to keep). */
export function ReturnSlip({ ret }: { ret: SaleReturn }) {
  const barcode = useMemo(() => {
    if (!ret.creditNoteNo) return '';
    try {
      return bwipjs.toSVG({ bcid: 'code128', text: ret.creditNoteNo, height: 8, includetext: false });
    } catch {
      return '';
    }
  }, [ret.creditNoteNo]);
  return (
    <div className="receipt-sheet" aria-hidden>
      <div className="receipt">
        <h1>{ret.shop.name}</h1>
        <div className="c">RETURN</div>
        <hr />
        <div className="row"><span>Return</span><span>{ret.returnNo}</span></div>
        <div className="row"><span>Bill</span><span>{ret.invoiceNo}</span></div>
        <div className="row"><span>Date</span><span>{dateTime(ret.returnedAt)}</span></div>
        <div className="row"><span>Cashier</span><span>{ret.cashier}</span></div>
        {ret.customerName && <div className="row"><span>Customer</span><span>{ret.customerName}</span></div>}
        <hr />
        {ret.lines.map((l) => (
          <div key={l.lineNo} style={{ marginBottom: '1.5mm' }}>
            <div>{l.label}</div>
            <div className="row muted"><span>{l.qty} × {amount(l.unitPrice, false)}{l.discount > 0 ? `  −${amount(l.discount, false)}` : ''}</span><span>{amount(l.lineTotal, false)}</span></div>
          </div>
        ))}
        <hr />
        <div className="row big"><span>{REFUND_LABEL[ret.refundMethod]}</span><span>Rs {amount(ret.total, false)}</span></div>
        {ret.creditNoteNo && (
          <>
            <hr />
            <div className="c big">CREDIT NOTE {ret.creditNoteNo}</div>
            <div className="c">Spend it on your next purchase. Keep this slip.</div>
            {barcode && <div dangerouslySetInnerHTML={{ __html: barcode }} />}
          </>
        )}
        <hr />
        <div className="c muted">Reason: {ret.reason}</div>
      </div>
    </div>
  );
}
