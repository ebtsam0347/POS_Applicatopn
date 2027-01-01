import { useEffect, useState } from 'react';
import { useBranding } from '@/lib/branding';
import { ShopMark } from '@/components/ShopMark';
import { shortAmount } from '@/lib/format';
import { useDisplayState } from './display';
import './customer-display.css';

/**
 * The screen that faces the customer: a welcome while the till is idle, every line and
 * the total while the bill is rung up, then a thank-you with points and savings.
 * It only shows what the till sends (BroadcastChannel); it can change nothing.
 */
export function CustomerDisplay() {
  const b = useBranding();
  const s = useDisplayState();
  const [thanksUntil, setThanksUntil] = useState(0);
  const [now, setNow] = useState(() => Date.now());

  // The thank-you stays for 20 seconds after a sale, then the welcome comes back.
  const doneNo = s?.done?.invoiceNo;
  useEffect(() => { if (doneNo) setThanksUntil(Date.now() + 20_000); }, [doneNo]);
  useEffect(() => {
    const t = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(t);
  }, []);
  useEffect(() => { document.title = `${b.name} · Customer screen`; }, [b.name]);

  const billing = !!s && s.lines.length > 0;
  const thanks = !billing && !!s?.done && now < thanksUntil;
  const ticker = [
    b.policy || 'Exchange within 7 days with your bill',
    'Pay by cash, card, JazzCash or Easypaisa',
    b.website ? `Shop online at ${b.website}` : '',
    b.social ? `Follow us ${b.social}` : '',
  ].filter(Boolean);

  return (
    <div className="cd">
      <header className="cd-head">
        <ShopMark size={52} />
        <div className="cd-brand">
          <h1>{b.name}</h1>
          <span>{b.tagline || b.address || 'Welcome'}</span>
        </div>
        <div style={{ flex: 1 }} />
        {billing && <span className="cd-live"><i />Your bill is being rung up</span>}
        {s?.cashier && <span className="cd-muted">Served by {s.cashier}</span>}
      </header>

      {billing ? (
        <div className="cd-body">
          <section className="cd-card cd-lines">
            <div className="cd-lines-head">
              <h2>Your bill</h2>
              <span>{s.lines.length} item{s.lines.length === 1 ? '' : 's'} · {s.pieces} piece{s.pieces === 1 ? '' : 's'}</span>
            </div>
            <div className="cd-scroll">
              {s.lines.map((l, i) => (
                <div key={i} className={`cd-line${i === s.lines.length - 1 ? ' cd-new' : ''}`}>
                  <span className="cd-qty">{l.qty}×</span>
                  <div className="cd-name"><strong>{l.name}</strong><span>{l.variant}</span></div>
                  <div className="cd-amt">
                    {l.net < l.gross && <s>Rs {shortAmount(l.gross)}</s>}
                    <strong className={l.net < l.gross ? 'cd-good' : ''}>Rs {shortAmount(l.net)}</strong>
                  </div>
                </div>
              ))}
            </div>
            {s.discount > 0 && (
              <div className="cd-sub">
                <div><span>Items at full price</span><span>Rs {shortAmount(s.gross)}</span></div>
                <div className="cd-good"><span>Your discount</span><span>−Rs {shortAmount(s.discount)}</span></div>
              </div>
            )}
          </section>

          <div className="cd-side">
            <section className="cd-total">
              <span className="cd-total-label">To pay</span>
              <span className="cd-total-num"><small>Rs</small>{shortAmount(s.total)}</span>
              {s.discount > 0 && <span className="cd-save">You save Rs {shortAmount(s.discount)} today</span>}
            </section>
            {s.customer && s.points !== null && (
              <section className="cd-card cd-points">
                <span className="cd-star" aria-hidden>★</span>
                <div>
                  <strong>{s.customer}, you have {s.points.toLocaleString('en-US')} points</strong>
                  <span>This bill earns you more. Ask us how to spend them.</span>
                </div>
              </section>
            )}
            {(b.website || b.social) && (
              <section className="cd-card cd-online">
                <strong>Shop online any time</strong>
                <span>{[b.website, b.social].filter(Boolean).join('  ·  ')}</span>
              </section>
            )}
          </div>
        </div>
      ) : thanks && s?.done ? (
        <div className="cd-hero">
          <div className="cd-hero-text">
            <span className="cd-check" aria-hidden>✓</span>
            <h2>Thank you{s.done.customer ? `, ${s.done.customer.split(' ')[0]}` : ''}!</h2>
            <p>Bill {s.done.invoiceNo} · Rs {shortAmount(s.done.total)} paid.
              {s.done.change > 0 ? ` Your change is Rs ${shortAmount(s.done.change)}.` : ''}</p>
            <div className="cd-chips">
              {s.done.earned > 0 && (
                <span className="cd-chip cd-chip-gold"><b>+{s.done.earned} points</b>
                  {s.done.balance !== null && <small>{s.done.balance.toLocaleString('en-US')} in total</small>}</span>
              )}
              {b.footer && <span className="cd-chip">{b.footer}</span>}
            </div>
          </div>
          <Motif />
        </div>
      ) : (
        <div className="cd-hero">
          <div className="cd-hero-text">
            <span className="cd-hi">Assalam o Alaikum</span>
            <h2>Welcome to<br />{b.name}</h2>
            <p>Your items and the total show here as they are scanned, so you can check every line before you pay.</p>
          </div>
          <Motif />
        </div>
      )}

      <footer className="cd-ticker" aria-label="Shop notes">
        <div className="cd-track">
          {[...ticker, ...ticker].map((t, i) => <span key={i}><i />{t}</span>)}
        </div>
      </footer>
    </div>
  );
}

/** The grid mark: squares in the shop's colours, a nod to the name. */
function Motif() {
  const fills = ['#8E2A27', '#0E6E66', '#F7F3EC', '#2A2420', '#E3B35C'];
  const pattern = [2, 3, 0, 3, 3, 3, 1, 3, 2, 3, 0, 3, 2, 3, 1, 3, 2, 3, 4, 3, 3, 3, 1, 3, 0];
  return (
    <div className="cd-motif" aria-hidden>
      {pattern.map((k, i) => <span key={i} style={{ background: fills[k], borderRadius: i % 7 === 3 ? '50%' : 10 }} />)}
    </div>
  );
}
