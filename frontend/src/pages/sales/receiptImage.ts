import bwipjs from 'bwip-js/browser';
import { amount, dateTime } from '@/lib/format';
import type { Invoice } from './api';

/**
 * Draws the bill as a PNG, laid out like the printed 80 mm slip, for sending on WhatsApp.
 * Drawn straight onto a canvas (no page capture), so it looks the same on every computer.
 */
export async function receiptImage(inv: Invoice, logo?: string): Promise<Blob> {
  await document.fonts?.ready;
  const W = 600;
  const PAD = 36;
  const SCALE = 2;
  const canvas = document.createElement('canvas');
  canvas.width = W * SCALE;
  canvas.height = 5000 * SCALE;
  const ctx = canvas.getContext('2d');
  if (!ctx) throw new Error('This browser cannot draw the bill.');
  ctx.scale(SCALE, SCALE);
  ctx.fillStyle = '#fff';
  ctx.fillRect(0, 0, W, 5000);
  ctx.textBaseline = 'alphabetic';

  const FONT = 'Inter, "Segoe UI", Arial, sans-serif';
  const INK = '#111';
  const SOFT = '#555';
  const right = W - PAD;
  const inner = W - PAD * 2;
  let y = PAD;

  const font = (size: number, weight = 400, italic = false) => {
    ctx.font = `${italic ? 'italic ' : ''}${weight} ${size}px ${FONT}`;
  };
  const spacing = (px: number) => {
    (ctx as CanvasRenderingContext2D & { letterSpacing?: string }).letterSpacing = `${px}px`;
  };
  const text = (s: string, x: number, align: CanvasTextAlign = 'left', color = INK) => {
    ctx.fillStyle = color;
    ctx.textAlign = align;
    ctx.fillText(s, x, y);
  };
  const wrap = (s: string, max: number): string[] => {
    const out: string[] = [];
    for (const para of s.split('\n')) {
      let line = '';
      for (const word of para.split(/\s+/).filter(Boolean)) {
        const next = line ? `${line} ${word}` : word;
        if (ctx.measureText(next).width > max && line) { out.push(line); line = word; } else { line = next; }
      }
      out.push(line);
    }
    return out;
  };
  const centred = (s: string, size: number, weight = 400, color = INK, italic = false, gap = 6) => {
    font(size, weight, italic);
    for (const l of wrap(s, inner)) { y += size; text(l, W / 2, 'center', color); y += gap; }
  };
  const rule = (dash: number[] = [], width = 1, color = INK) => {
    ctx.save();
    ctx.strokeStyle = color;
    ctx.lineWidth = width;
    ctx.setLineDash(dash);
    ctx.beginPath();
    ctx.moveTo(PAD, y);
    ctx.lineTo(right, y);
    ctx.stroke();
    ctx.restore();
  };
  const pair = (k: string, v: string, size = 17, bold = false, keyColor = SOFT) => {
    y += size + 2;
    font(size, bold ? 700 : 400);
    text(k, PAD, 'left', bold ? INK : keyColor);
    font(size, bold ? 700 : 500);
    text(v, right, 'right');
    y += 5;
  };
  const box = (x: number, top: number, w: number, h: number, r: number) => {
    ctx.beginPath();
    ctx.roundRect(x, top, w, h, r);
  };

  // ---- letterhead
  if (logo) {
    const img = await loadImage(logo).catch(() => null);
    if (img) {
      const s = Math.min(240 / img.naturalWidth, 110 / img.naturalHeight, 1);
      const w = img.naturalWidth * s;
      const h = img.naturalHeight * s;
      ctx.drawImage(img, (W - w) / 2, y, w, h);
      y += h + 14;
    }
  }
  spacing(3);
  centred(inv.shop.name.toUpperCase(), 32, 800, INK, false, 4);
  spacing(0);
  if (inv.shop.tagline) centred(inv.shop.tagline, 17, 400, '#333', true, 4);
  if (inv.shop.address) centred(inv.shop.address, 15, 400, SOFT, false, 3);
  const contact = [inv.shop.phone && `Ph ${inv.shop.phone}`, inv.shop.taxNo && `NTN ${inv.shop.taxNo}`].filter(Boolean).join('   ·   ');
  if (contact) centred(contact, 15, 400, SOFT, false, 3);

  // ---- band
  y += 14;
  rule([], 2.5);
  y += 30;
  font(16, 700);
  spacing(7);
  text('SALE RECEIPT', W / 2, 'center');
  spacing(0);
  y += 14;
  rule([], 2.5);
  y += 8;

  // ---- who and when
  pair('Bill no', inv.invoiceNo);
  pair('Date', dateTime(inv.soldAt));
  pair('Cashier', inv.cashier);
  if (inv.salesmanName) pair('Salesman', inv.salesmanName);
  if (inv.customerName) pair('Customer', `${inv.customerName}${inv.customerPhone ? ` · ${inv.customerPhone}` : ''}`);

  // ---- items
  y += 14;
  rule([6, 4]);
  y += 24;
  font(14, 700);
  spacing(1);
  text('ITEM  ·  QTY × RATE', PAD, 'left');
  text('AMOUNT', right, 'right');
  spacing(0);
  y += 12;
  rule([6, 4]);
  inv.lines.forEach((l, i) => {
    const cut = l.label.indexOf(' — ');
    const name = cut < 0 ? l.label : l.label.slice(0, cut);
    const options = cut < 0 ? '' : l.label.slice(cut + 3);
    y += 8;
    font(18, 600);
    wrap(`${i + 1}. ${name}`, inner).forEach((ln) => { y += 20; text(ln, PAD); y += 2; });
    const sub = [options, l.sku].filter(Boolean).join('  ·  ');
    if (sub) { font(14); y += 17; text(sub, PAD + 22, 'left', SOFT); }
    font(16);
    y += 22;
    text(`${l.qty} × ${amount(l.unitPrice, false)}`, PAD + 22);
    font(16, 700);
    text(amount(l.qty * l.unitPrice, false), right, 'right');
    y += 10;
    rule([2, 3], 1, '#aaa');
  });

  // ---- totals
  y += 6;
  const pieces = inv.lines.reduce((s, l) => s + l.qty, 0);
  pair(`Subtotal (${pieces} pc${pieces === 1 ? '' : 's'})`, amount(inv.gross, false));
  if (inv.discount > 0) {
    const p = inv.gross ? (inv.discount / inv.gross) * 100 : 0;
    pair(`Discount${Math.abs(p - Math.round(p)) < 0.05 ? ` (${Math.round(p)}%)` : ''}`, `−${amount(inv.discount, false)}`);
  }
  if (inv.roundOff !== 0) pair('Rounding', `${inv.roundOff > 0 ? '+' : '−'}${amount(Math.abs(inv.roundOff), false)}`);

  y += 12;
  ctx.fillStyle = '#111';
  box(PAD, y, inner, 58, 8);
  ctx.fill();
  y += 38;
  font(16, 700);
  spacing(5);
  text('TOTAL', PAD + 18, 'left', '#fff');
  spacing(0);
  font(27, 800);
  text(`Rs ${amount(inv.total, false)}`, right - 18, 'right', '#fff');
  y += 32;

  for (const p of inv.payments) pair(`Paid by ${p.methodName}${p.reference ? ` (${p.reference})` : ''}`, amount(p.amount, false));
  if (inv.changeDue > 0) {
    const cashIn = inv.tendered - inv.payments.filter((p) => p.kind !== 'CASH').reduce((s, p) => s + p.amount, 0);
    pair('Cash received', amount(cashIn, false));
    pair('Change returned', amount(inv.changeDue, false), 17, true);
  }

  if (inv.discount > 0) {
    y += 14;
    ctx.strokeStyle = INK;
    ctx.lineWidth = 1.5;
    box(PAD, y, inner, 42, 8);
    ctx.stroke();
    y += 28;
    font(17, 700);
    text(`You saved Rs ${amount(inv.discount, false)} today`, W / 2, 'center');
    y += 18;
  }

  if (inv.loyalty && (inv.loyalty.earned > 0 || inv.loyalty.redeemed > 0)) {
    y += 14;
    rule([6, 4]);
    y += 22;
    font(13, 700);
    spacing(2);
    text('LOYALTY POINTS', PAD);
    spacing(0);
    y += 2;
    if (inv.loyalty.redeemed > 0) pair('Used on this bill', String(inv.loyalty.redeemed));
    if (inv.loyalty.earned > 0) pair('Earned on this bill', `+${inv.loyalty.earned}`);
    pair('Your balance', String(inv.loyalty.balance), 17, true);
  }

  // ---- closing
  y += 16;
  rule([6, 4]);
  y += 8;
  if (inv.shop.policy) centred(inv.shop.policy, 14, 400, '#333', false, 3);
  const code = barcode(inv.invoiceNo);
  if (code) {
    y += 10;
    const w = Math.min(380, inner);
    const h = 64;
    ctx.imageSmoothingEnabled = false;
    ctx.drawImage(code, (W - w) / 2, y, w, h);
    ctx.imageSmoothingEnabled = true;
    y += h;
  }
  spacing(2);
  centred(inv.invoiceNo, 13, 500, SOFT, false, 4);
  spacing(0);
  y += 6;
  centred(inv.shop.footer || 'Thank you for shopping with us!', 19, 700, INK, false, 4);
  const online = [inv.shop.website, inv.shop.social].filter(Boolean).join('   ·   ');
  if (online) centred(online, 15, 500, SOFT, false, 3);
  y += PAD;

  // Crop to the height used
  const out = document.createElement('canvas');
  out.width = W * SCALE;
  out.height = Math.ceil(y * SCALE);
  out.getContext('2d')!.drawImage(canvas, 0, 0);
  return new Promise((resolve, reject) => out.toBlob((b) => (b ? resolve(b) : reject(new Error('Could not make the picture.'))), 'image/png'));
}

function barcode(text: string): HTMLCanvasElement | null {
  try {
    const c = document.createElement('canvas');
    bwipjs.toCanvas(c, { bcid: 'code128', text, scale: 3, height: 12, includetext: false });
    return c;
  } catch {
    return null;
  }
}

function loadImage(src: string): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const i = new Image();
    i.onload = () => resolve(i);
    i.onerror = reject;
    i.src = src;
  });
}
