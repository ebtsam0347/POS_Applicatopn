import { theme as antdTheme } from 'antd';
import { createContext, useContext, useMemo, type CSSProperties } from 'react';

import { CURRENCY, LOCALE } from '@/config/locale';

const { useToken } = antdTheme;

// `Intl.NumberFormat` is ~150µs to construct; cache by the small set of
// option permutations MoneyCell actually uses so list-heavy pages don't
// rebuild a formatter per row.
const FORMATTER_CACHE = new Map<string, Intl.NumberFormat>();
function getMoneyFormatter(
  compact: boolean,
  maxFrac: number,
  minFrac: number,
  showSign: boolean,
): Intl.NumberFormat {
  const key = `${compact ? 'c' : 's'}|${maxFrac}|${minFrac}|${showSign ? '+' : '-'}`;
  let f = FORMATTER_CACHE.get(key);
  if (!f) {
    f = new Intl.NumberFormat(LOCALE, {
      style: 'currency',
      currency: CURRENCY,
      notation: compact ? 'compact' : 'standard',
      maximumFractionDigits: maxFrac,
      minimumFractionDigits: minFrac,
      signDisplay: showSign ? 'exceptZero' : 'auto',
    });
    FORMATTER_CACHE.set(key, f);
  }
  return f;
}

/**
 * Default max fraction digits for every MoneyCell below the provider, when
 * the cell doesn't pass its own. The termination / final-settlement drawers
 * set 0 so all their amounts read in whole rupees.
 */
const MoneyFractionDigitsContext = createContext<number | undefined>(undefined);
export const MoneyFractionDigitsProvider = MoneyFractionDigitsContext.Provider;

export type MoneyCellProps = {
  amount: number;
  /** Use compact notation — e.g. Rs 14.2M. Default false. */
  compact?: boolean;
  /**
   * Override max fraction digits. Default 0 (whole rupees — the backend sends
   * every amount in whole rupees) in normal mode, 1 in compact mode.
   */
  maximumFractionDigits?: number;
  minimumFractionDigits?: number;
  /** Always render an explicit + on positive values. Default false. */
  showSign?: boolean;
  /** Color positive green and negative red via tokens. Default false. */
  coloredSign?: boolean;
  /**
   * Render a negative amount as "Rs -2,000" (sign after the symbol) in a
   * muted red, leaving positives untouched. For amounts where negative is a
   * legitimate value that must stand out, e.g. a short-term advance paid back
   * to the employee. Default false.
   */
  mutedNegative?: boolean;
  className?: string;
  style?: CSSProperties;
};

export function MoneyCell({
  amount,
  compact = false,
  maximumFractionDigits,
  minimumFractionDigits,
  showSign = false,
  coloredSign = false,
  mutedNegative = false,
  className,
  style,
}: MoneyCellProps) {
  const { token } = useToken();
  const contextMaxFrac = useContext(MoneyFractionDigitsContext);

  const maxFrac = maximumFractionDigits ?? contextMaxFrac ?? (compact ? 1 : 0);
  const minFrac = Math.min(minimumFractionDigits ?? 0, maxFrac);

  // A missing or non-numeric amount renders as an em dash rather than
  // "RsNaN". Backend contract drift (a renamed money field) used to leak
  // straight into the cell as NaN; this keeps it from reaching the user,
  // though the caller still needs fixing at the source.
  const formatted = useMemo(() => {
    if (typeof amount !== 'number' || !Number.isFinite(amount)) return '—';
    const formatter = getMoneyFormatter(compact, maxFrac, minFrac, showSign);
    if (mutedNegative && amount < 0) return signAfterSymbol(formatter, amount);
    return formatter.format(amount);
  }, [amount, compact, maxFrac, minFrac, showSign, mutedNegative]);

  const negativeMuted = mutedNegative && amount < 0;
  const color = negativeMuted
    ? token.colorError
    : coloredSign
      ? amount > 0
        ? token.colorSuccess
        : amount < 0
          ? token.colorError
          : undefined
      : undefined;

  return (
    <span
      className={className}
      style={{
        fontVariantNumeric: 'tabular-nums',
        color,
        opacity: negativeMuted ? 0.8 : undefined,
        ...style,
      }}
    >
      {formatted}
    </span>
  );
}

/**
 * "Rs -2,000" rather than Intl's "-Rs 2,000": the minus moves past the
 * currency symbol so a negative reads like the positive figure with a sign.
 */
function signAfterSymbol(formatter: Intl.NumberFormat, amount: number): string {
  const parts = formatter.formatToParts(amount);
  const sign = parts.filter((p) => p.type === 'minusSign').map((p) => p.value).join('');
  const rest = parts.filter((p) => p.type !== 'minusSign');
  const at = rest.findIndex((p) => p.type === 'integer' || p.type === 'compact');
  if (!sign || at < 0) return parts.map((p) => p.value).join('');
  return [...rest.slice(0, at).map((p) => p.value), sign, ...rest.slice(at).map((p) => p.value)].join('');
}
