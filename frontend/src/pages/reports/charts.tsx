import { useState } from 'react';
import { theme } from 'antd';

/**
 * Small single-series charts drawn in SVG (no chart library needed). One colour
 * (the theme's primary), thin bars with rounded tops, a recessive grid, and a
 * hover read-out above the plot so a value is never colour-alone.
 */
export type BarDatum = { key: string; label: string; value: number; detail?: string };

export function ColumnChart({ data, height = 180, format, emptyText = 'No sales in this period' }: {
  data: BarDatum[]; height?: number; format: (v: number) => string; emptyText?: string;
}) {
  const { token } = theme.useToken();
  const [hover, setHover] = useState<number | null>(null);
  const max = Math.max(0, ...data.map((d) => d.value));
  const min = Math.min(0, ...data.map((d) => d.value));
  const span = max - min || 1;
  const W = 1000;
  const H = height;
  const pad = 4;
  const step = W / Math.max(data.length, 1);
  const barW = Math.max(2, Math.min(36, step * 0.62));
  const y = (v: number) => pad + ((max - v) / span) * (H - pad * 2);
  const zero = y(0);
  const labelEvery = Math.ceil(data.length / 12);
  const shown = hover != null ? data[hover] : null;

  if (data.length === 0 || (max === 0 && min === 0)) {
    return <div style={{ height: H, display: 'grid', placeItems: 'center', color: token.colorTextTertiary }}>{emptyText}</div>;
  }
  return (
    <div>
      <div style={{ height: 22, fontSize: 13, color: token.colorTextSecondary }}>
        {shown ? <><strong style={{ color: token.colorText }}>{shown.label}</strong> · {format(shown.value)}{shown.detail ? ` · ${shown.detail}` : ''}</>
          : <>Highest {format(max)} · hover a bar for details</>}
      </div>
      <svg viewBox={`0 0 ${W} ${H}`} width="100%" height={H} preserveAspectRatio="none" role="img"
        aria-label="Bar chart" onMouseLeave={() => setHover(null)} style={{ display: 'block' }}>
        {[0.25, 0.5, 0.75].map((f) => (
          <line key={f} x1={0} x2={W} y1={pad + f * (H - pad * 2)} y2={pad + f * (H - pad * 2)}
            stroke={token.colorBorderSecondary} strokeDasharray="4 6" vectorEffect="non-scaling-stroke" />
        ))}
        <line x1={0} x2={W} y1={zero} y2={zero} stroke={token.colorBorder} vectorEffect="non-scaling-stroke" />
        {data.map((d, i) => {
          const top = Math.min(y(d.value), zero);
          const h = Math.max(Math.abs(zero - y(d.value)), d.value === 0 ? 0 : 1);
          const x = i * step + (step - barW) / 2;
          return (
            <g key={d.key} onMouseEnter={() => setHover(i)}>
              <rect x={i * step} y={0} width={step} height={H} fill="transparent" />
              <rect x={x} y={top} width={barW} height={h} rx={Math.min(4, barW / 2)}
                fill={d.value < 0 ? token.colorError : token.colorPrimary} opacity={hover == null || hover === i ? 1 : 0.45} />
            </g>
          );
        })}
      </svg>
      <div style={{ display: 'flex', fontSize: 11, color: token.colorTextTertiary, marginTop: 4 }}>
        {data.map((d, i) => (
          <div key={d.key} style={{ flex: 1, textAlign: 'center', overflow: 'hidden', whiteSpace: 'nowrap' }}>
            {i % labelEvery === 0 ? d.label.split(' ')[0] : ''}
          </div>
        ))}
      </div>
    </div>
  );
}

/** Horizontal bars with the name and value written beside each bar. */
export function BarList({ data, format }: { data: BarDatum[]; format: (v: number) => string }) {
  const { token } = theme.useToken();
  const max = Math.max(1, ...data.map((d) => Math.abs(d.value)));
  if (data.length === 0) return <div style={{ color: token.colorTextTertiary, padding: '12px 0' }}>Nothing in this period</div>;
  return (
    <div style={{ display: 'grid', gap: 10 }}>
      {data.map((d) => (
        <div key={d.key}>
          <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 13, marginBottom: 4, gap: 8 }}>
            <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{d.label}</span>
            <span className="money" style={{ color: token.colorTextSecondary, whiteSpace: 'nowrap' }}>
              {format(d.value)}{d.detail ? ` · ${d.detail}` : ''}
            </span>
          </div>
          <div style={{ height: 8, borderRadius: 4, background: token.colorFillTertiary }}>
            <div style={{ width: `${(Math.abs(d.value) / max) * 100}%`, height: '100%', borderRadius: 4,
              background: d.value < 0 ? token.colorError : token.colorPrimary }} />
          </div>
        </div>
      ))}
    </div>
  );
}
