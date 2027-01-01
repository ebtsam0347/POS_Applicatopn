import { useEffect, useRef, useState } from 'react';
import { Button, Flex, InputNumber, Popover, theme } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { Link } from '@tanstack/react-router';
import dayjs from 'dayjs';
import { Pencil, Trophy } from 'lucide-react';
import { http } from '@/lib/http';
import { shortAmount } from '@/lib/format';
import { fanfare } from '@/lib/sound';
import { salesApi, type InvoiceSummary } from './api';

type Page<T> = { items: T[] };

/**
 * A quiet pill in the till's header: a ring filling towards today's sales target and the
 * shift's takings. Clicking it shows the detail (bills, average bill, last bills) and lets
 * the target be changed. When a sale crosses the target, confetti falls and a fanfare plays.
 */
export function ShiftPulse({ shiftId, branchId }: { shiftId: number; branchId: number }) {
  const { token } = theme.useToken();
  const key = `ug.till.target.${branchId}`;
  const [target, setTarget] = useState<number>(() => {
    try { return Number(localStorage.getItem(key)) || 50000; } catch { return 50000; }
  });
  const [draft, setDraft] = useState<number | null>(null);
  const [open, setOpen] = useState(false);
  const summary = useQuery({ queryKey: ['shift-summary', shiftId], queryFn: () => salesApi.summary(shiftId), staleTime: 10_000 });
  const today = dayjs().format('YYYY-MM-DD');
  const recent = useQuery({
    queryKey: ['till-recent', today, summary.data?.bills],
    queryFn: () => http.get<Page<InvoiceSummary>>(`/sales/invoices?from=${today}&to=${today}&size=5`),
    enabled: open,
  });

  const sales = summary.data?.total ?? 0;
  const bills = summary.data?.bills ?? 0;
  const avg = bills ? Math.round(sales / bills) : 0;
  const pct = target > 0 ? Math.min(1, sales / target) : 0;
  const reached = target > 0 && sales >= target;

  // Celebrate once, at the sale that crosses the target while this till is open.
  const wasBelow = useRef<boolean | null>(null);
  const [party, setParty] = useState(0);
  useEffect(() => {
    if (!summary.data) return;
    if (wasBelow.current === true && reached) { setParty(Date.now()); fanfare(); }
    wasBelow.current = !reached;
  }, [summary.data, reached]);
  useEffect(() => {
    if (!party) return;
    const t = window.setTimeout(() => setParty(0), 3600);
    return () => window.clearTimeout(t);
  }, [party]);

  const save = () => {
    if (draft && draft > 0) {
      setTarget(draft);
      try { localStorage.setItem(key, String(draft)); } catch { /* this page only */ }
    }
    setDraft(null);
  };

  const R = 13;
  const C = 2 * Math.PI * R;
  const ringColor = reached ? token.colorWarning : token.colorPrimary;

  const detail = (
    <div style={{ width: 320 }}>
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, minmax(0, 1fr))', gap: 8, marginBottom: 14 }}>
        {[['Sales', `Rs ${shortAmount(sales)}`], ['Bills', String(bills)], ['Average', `Rs ${shortAmount(avg)}`]].map(([k, v]) => (
          <div key={k} style={{ padding: '8px 10px', borderRadius: 10, background: token.colorFillQuaternary }}>
            <div style={{ fontSize: 11.5, color: token.colorTextSecondary }}>{k}</div>
            <div className="money" style={{ fontSize: 16, fontWeight: 700, color: token.colorTextHeading }}>{v}</div>
          </div>
        ))}
      </div>
      <Flex justify="space-between" align="center" style={{ fontSize: 13, marginBottom: 6 }}>
        <span style={{ color: token.colorTextSecondary }}>Today's target</span>
        {draft === null ? (
          <Button type="link" size="small" icon={<Pencil size={12} />} onClick={() => setDraft(target)} style={{ paddingInline: 0 }}>
            Rs {shortAmount(target)}
          </Button>
        ) : (
          <Flex gap={6}>
            <InputNumber size="small" autoFocus min={1000} step={5000} precision={0} prefix="Rs" value={draft} onChange={setDraft}
              onPressEnter={save} style={{ width: 130 }} />
            <Button size="small" type="primary" onClick={save}>Save</Button>
          </Flex>
        )}
      </Flex>
      <div style={{ height: 8, borderRadius: 99, background: token.colorFillSecondary, overflow: 'hidden' }}>
        <div style={{ height: '100%', width: `${pct * 100}%`, borderRadius: 99, background: ringColor, transition: 'width .6s ease' }} />
      </div>
      <div style={{ fontSize: 12, color: reached ? token.colorWarningText : token.colorTextSecondary, marginTop: 6 }}>
        {reached ? 'Target reached. Well done!' : `Rs ${shortAmount(target - sales)} to go, about ${Math.max(1, Math.ceil((target - sales) / (avg || 2500)))} more bills`}
      </div>
      <Flex justify="space-between" align="center" style={{ margin: '16px 0 4px', fontSize: 13, fontWeight: 600 }}>
        <span>Last bills today</span>
        <Link to="/sales/invoices" style={{ fontSize: 12, fontWeight: 500 }}>All bills</Link>
      </Flex>
      {(recent.data?.items ?? []).length === 0 ? (
        <div style={{ fontSize: 12.5, color: token.colorTextTertiary, padding: '6px 0' }}>No bills yet today.</div>
      ) : recent.data!.items.map((b) => (
        <Flex key={b.id} align="center" gap={8} style={{ padding: '6px 0', borderTop: `1px solid ${token.colorBorderSecondary}`, fontSize: 13 }}>
          <span style={{ width: 7, height: 7, borderRadius: 99, background: b.status === 'VOIDED' ? token.colorError : token.colorSuccess }} />
          <span style={{ color: token.colorTextTertiary, width: 58 }}>{dayjs(b.soldAt).format('h:mm A')}</span>
          <span style={{ flex: 1, minWidth: 0, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{b.customerName ?? 'Walk-in'}</span>
          <span className="money" style={{ fontWeight: 600 }}>Rs {shortAmount(b.total)}</span>
        </Flex>
      ))}
    </div>
  );

  return (
    <>
      <Popover trigger="click" placement="bottomLeft" open={open} onOpenChange={(o) => { setOpen(o); if (!o) setDraft(null); }}
        content={detail} title="This shift">
        <button type="button" className="till-pulse-pill" aria-label={`This shift: Rs ${shortAmount(sales)} from ${bills} bills, ${Math.floor(pct * 100)}% of today's target`}
          style={{ display: 'inline-flex', alignItems: 'center', gap: 10, height: 40, padding: '0 14px 0 6px', borderRadius: 999, cursor: 'pointer',
            border: `1px solid ${reached ? token.colorWarningBorder : token.colorBorderSecondary}`,
            background: reached ? token.colorWarningBg : token.colorBgElevated, color: token.colorText, font: 'inherit' }}>
          <svg width="30" height="30" viewBox="0 0 30 30" aria-hidden style={{ transform: 'rotate(-90deg)' }}>
            <circle cx="15" cy="15" r={R} fill="none" stroke={token.colorFillSecondary} strokeWidth="3.5" />
            <circle cx="15" cy="15" r={R} fill="none" stroke={ringColor} strokeWidth="3.5" strokeLinecap="round"
              strokeDasharray={C} strokeDashoffset={C * (1 - pct)} style={{ transition: 'stroke-dashoffset .8s ease' }} />
          </svg>
          {reached && <Trophy size={15} color={token.colorWarning} style={{ marginLeft: -4 }} />}
          <span style={{ display: 'flex', flexDirection: 'column', lineHeight: 1.15, textAlign: 'left' }}>
            <span className="money" style={{ fontSize: 14, fontWeight: 700, color: token.colorTextHeading }}>Rs {shortAmount(sales)}</span>
            <span style={{ fontSize: 11, color: 'var(--app-topbar-text-muted)' }}>{bills} bill{bills === 1 ? '' : 's'} · {Math.floor(pct * 100)}% of target</span>
          </span>
        </button>
      </Popover>
      {party > 0 && <Confetti key={party} />}
    </>
  );
}

const COLORS = ['#8E2A27', '#0E6E66', '#E3B35C', '#4338CA', '#BE185D', '#15803D'];

/** Paper pieces falling from the top of the screen for a few seconds. */
function Confetti() {
  return (
    <div aria-hidden className="till-confetti">
      {Array.from({ length: 60 }, (_, i) => (
        <span key={i} style={{
          left: `${(i * 37 + (i % 5) * 7) % 100}%`, background: COLORS[i % COLORS.length],
          animationDelay: `${(i % 10) * 0.09}s`, animationDuration: `${2.4 + (i % 4) * 0.35}s`,
          width: i % 3 ? 8 : 11, height: i % 2 ? 14 : 8, borderRadius: i % 4 === 0 ? 99 : 2,
        }} />
      ))}
    </div>
  );
}
