import { useEffect, useRef, useState } from 'react';
import { Button, Flex, InputNumber, Popover, theme } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { Link } from '@tanstack/react-router';
import dayjs from 'dayjs';
import { Pencil, ReceiptText, Target, TrendingUp, Trophy, Users } from 'lucide-react';
import { http } from '@/lib/http';
import { shortAmount } from '@/lib/format';
import { salesApi, type InvoiceSummary } from './api';

type Page<T> = { items: T[] };

/**
 * The top of an empty bill: how this shift is going (sales, bills, average bill),
 * progress towards the day's target, and the last few bills. When a sale crosses the
 * target the bar bursts into confetti once.
 */
export function TillPulse({ shiftId, branchId }: { shiftId: number; branchId: number }) {
  const { token } = theme.useToken();
  const key = `ug.till.target.${branchId}`;
  const [target, setTarget] = useState<number>(() => {
    try { return Number(localStorage.getItem(key)) || 50000; } catch { return 50000; }
  });
  const [editing, setEditing] = useState<number | null>(null);
  const summary = useQuery({ queryKey: ['shift-summary', shiftId], queryFn: () => salesApi.summary(shiftId), staleTime: 10_000 });
  const today = dayjs().format('YYYY-MM-DD');
  const recent = useQuery({
    queryKey: ['till-recent', today, summary.data?.bills],
    queryFn: () => http.get<Page<InvoiceSummary>>(`/sales/invoices?from=${today}&to=${today}&size=4`),
    staleTime: 10_000,
  });

  const sales = summary.data?.total ?? 0;
  const bills = summary.data?.bills ?? 0;
  const avg = bills ? Math.round(sales / bills) : 0;
  const pct = Math.min(100, target > 0 ? (sales / target) * 100 : 0);
  const reached = sales >= target && target > 0;

  // Confetti once, when this shift's sales cross the target while the till is open.
  const wasBelow = useRef<boolean | null>(null);
  const [party, setParty] = useState(0);
  useEffect(() => {
    if (!summary.data) return;
    if (wasBelow.current === true && reached) setParty(Date.now());
    wasBelow.current = !reached;
  }, [summary.data, reached]);
  useEffect(() => {
    if (!party) return;
    const t = window.setTimeout(() => setParty(0), 3200);
    return () => window.clearTimeout(t);
  }, [party]);

  const saveTarget = () => {
    if (editing && editing > 0) {
      setTarget(editing);
      try { localStorage.setItem(key, String(editing)); } catch { /* per-browser only */ }
    }
    setEditing(null);
  };

  const stat = (Icon: typeof TrendingUp, label: string, value: string, color: string) => (
    <Flex vertical gap={4} style={{ minWidth: 0 }}>
      <Flex align="center" gap={6} style={{ fontSize: 12, color: token.colorTextSecondary }}>
        <span style={{ width: 22, height: 22, borderRadius: 7, display: 'grid', placeItems: 'center', color,
          background: `color-mix(in srgb, ${color} 12%, transparent)` }}><Icon size={13} /></span>{label}
      </Flex>
      <span className="money" style={{ fontSize: 22, fontWeight: 800, letterSpacing: '-0.02em', color: token.colorTextHeading }}>{value}</span>
    </Flex>
  );

  return (
    <div className="till-pulse" style={{ position: 'relative', display: 'grid', gridTemplateColumns: 'minmax(0, 1.4fr) minmax(0, 1fr)', gap: 14 }}>
      <div style={{ position: 'relative', overflow: 'hidden', padding: '16px 18px', borderRadius: 14, border: `1px solid ${token.colorBorderSecondary}`,
        background: `linear-gradient(135deg, color-mix(in srgb, ${token.colorPrimary} 6%, ${token.colorBgElevated}), ${token.colorBgElevated} 60%)` }}>
        {party > 0 && <Confetti key={party} />}
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, minmax(0, 1fr))', gap: 12 }}>
          {stat(TrendingUp, 'Sales this shift', `Rs ${shortAmount(sales)}`, token.colorPrimary)}
          {stat(ReceiptText, 'Bills', String(bills), token.colorInfo)}
          {stat(Users, 'Average bill', `Rs ${shortAmount(avg)}`, token.colorWarning)}
        </div>
        <Flex align="center" gap={10} style={{ marginTop: 14 }}>
          {reached ? <Trophy size={18} color={token.colorWarning} /> : <Target size={18} color={token.colorPrimary} />}
          <div style={{ flex: 1, height: 10, borderRadius: 999, background: token.colorFillSecondary, overflow: 'hidden' }}>
            <div style={{ height: '100%', width: `${pct}%`, borderRadius: 999, transition: 'width .6s ease',
              background: reached ? token.colorWarning : 'linear-gradient(90deg, var(--app-accent-grad-from), var(--app-accent-grad-to))' }} />
          </div>
          <span style={{ fontSize: 13, fontWeight: 700, color: reached ? token.colorWarningText : token.colorTextHeading, whiteSpace: 'nowrap' }}>
            {reached ? 'Target reached!' : `${Math.floor(pct)}% of Rs ${shortAmount(target)}`}
          </span>
          <Popover trigger="click" open={editing !== null} onOpenChange={(o) => setEditing(o ? target : null)} content={
            <Flex gap={8}>
              <InputNumber autoFocus min={1000} step={5000} precision={0} prefix="Rs" value={editing} onChange={setEditing}
                onPressEnter={saveTarget} style={{ width: 150 }} />
              <Button type="primary" onClick={saveTarget}>Save</Button>
            </Flex>
          } title="Today's sales target">
            <Button type="text" size="small" aria-label="Change today's target" icon={<Pencil size={13} />} />
          </Popover>
        </Flex>
        {!reached && target > sales && (
          <div style={{ marginTop: 6, fontSize: 12, color: token.colorTextSecondary }}>
            Rs {shortAmount(target - sales)} to go · about {Math.max(1, Math.ceil((target - sales) / (avg || 2500)))} more bills
          </div>
        )}
      </div>

      <div style={{ padding: '12px 14px', borderRadius: 14, border: `1px solid ${token.colorBorderSecondary}`, background: token.colorBgElevated,
        display: 'flex', flexDirection: 'column', gap: 4, minWidth: 0 }}>
        <Flex justify="space-between" align="center" style={{ marginBottom: 2 }}>
          <span style={{ fontSize: 13, fontWeight: 600, color: token.colorTextHeading }}>Last bills today</span>
          <Link to="/sales/invoices" style={{ fontSize: 12 }}>All bills</Link>
        </Flex>
        {(recent.data?.items ?? []).length === 0 ? (
          <span style={{ fontSize: 12.5, color: token.colorTextTertiary, padding: '10px 0' }}>No bills yet today. The first one shows here.</span>
        ) : recent.data!.items.map((b) => (
          <Flex key={b.id} align="center" gap={10} style={{ padding: '5px 0', borderTop: `1px solid ${token.colorBorderSecondary}`, fontSize: 13 }}>
            <span style={{ width: 8, height: 8, borderRadius: 99, flexShrink: 0,
              background: b.status === 'VOIDED' ? token.colorError : token.colorSuccess }} />
            <span style={{ fontWeight: 600, minWidth: 0, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
              {b.customerName ?? 'Walk-in'}
            </span>
            <span style={{ color: token.colorTextTertiary, fontSize: 12 }}>{dayjs(b.soldAt).format('h:mm A')}</span>
            <div style={{ flex: 1 }} />
            <span className="money" style={{ fontWeight: 700 }}>Rs {shortAmount(b.total)}</span>
          </Flex>
        ))}
      </div>
    </div>
  );
}

const COLORS = ['#8E2A27', '#0E6E66', '#E3B35C', '#4338CA', '#BE185D', '#15803D'];

/** A short burst of paper pieces over the target card. */
function Confetti() {
  return (
    <div aria-hidden className="till-confetti">
      {Array.from({ length: 28 }, (_, i) => (
        <span key={i} style={{
          left: `${(i * 37) % 100}%`, background: COLORS[i % COLORS.length],
          animationDelay: `${(i % 7) * 0.08}s`, transform: `rotate(${i * 23}deg)`,
          width: i % 3 ? 7 : 10, height: i % 2 ? 12 : 7, borderRadius: i % 4 === 0 ? 99 : 2,
        }} />
      ))}
    </div>
  );
}
