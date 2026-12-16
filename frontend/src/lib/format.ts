import dayjs from 'dayjs';

export function dateTime(v: string | null | undefined): string {
  return v ? dayjs(v).format('DD MMM YYYY, h:mm A') : '—';
}

export function rupees(v: number | string): string {
  const n = typeof v === 'string' ? Number(v) : v;
  return `Rs ${Math.round(n).toLocaleString('en-US')}`;
}

/** "Chrome on Windows" from a user-agent string. */
export function device(ua: string | null | undefined): string {
  if (!ua) return 'Unknown device';
  const browser = /Edg\//.test(ua) ? 'Edge' : /Chrome\//.test(ua) ? 'Chrome' : /Firefox\//.test(ua) ? 'Firefox'
    : /Safari\//.test(ua) ? 'Safari' : 'Browser';
  const os = /Windows/.test(ua) ? 'Windows' : /Android/.test(ua) ? 'Android' : /iPhone|iPad/.test(ua) ? 'iOS'
    : /Mac OS/.test(ua) ? 'macOS' : /Linux/.test(ua) ? 'Linux' : '';
  return os ? `${browser} on ${os}` : browser;
}

/** Accounting amount with 2 decimals; empty for zero. */
export function amount(v: number | null | undefined, blankZero = true): string {
  if (v == null || (blankZero && Number(v) === 0)) return '';
  return Number(v).toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

/** Like amount, but whole rupees show without ".00" (prices at the till are almost always whole). */
export function shortAmount(v: number | null | undefined): string {
  if (v == null) return '';
  const n = Number(v);
  return n.toLocaleString('en-US', { minimumFractionDigits: Number.isInteger(n) ? 0 : 2, maximumFractionDigits: 2 });
}

export function dateOnly(v: string | null | undefined): string {
  return v ? dayjs(v).format('DD MMM YYYY') : '—';
}
