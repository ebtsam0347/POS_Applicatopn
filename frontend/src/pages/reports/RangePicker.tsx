import { DatePicker, Segmented } from 'antd';
import dayjs, { type Dayjs } from 'dayjs';

export type Range = [Dayjs, Dayjs];

const PRESETS: Record<string, () => Range> = {
  Today: () => [dayjs(), dayjs()],
  Yesterday: () => [dayjs().subtract(1, 'day'), dayjs().subtract(1, 'day')],
  '7 days': () => [dayjs().subtract(6, 'day'), dayjs()],
  'This month': () => [dayjs().startOf('month'), dayjs()],
  'Last month': () => [dayjs().subtract(1, 'month').startOf('month'), dayjs().subtract(1, 'month').endOf('month')],
};

export const defaultRange = (): Range => PRESETS['This month']();

function presetOf([a, b]: Range): string | null {
  return Object.keys(PRESETS).find((k) => {
    const [x, y] = PRESETS[k]();
    return x.isSame(a, 'day') && y.isSame(b, 'day');
  }) ?? null;
}

/** Quick presets plus a free date range, in one row. */
export function ReportRange({ value, onChange }: { value: Range; onChange: (r: Range) => void }) {
  const preset = presetOf(value);
  return (
    <>
      <Segmented value={preset ?? 'Custom'} options={[...Object.keys(PRESETS), { label: 'Custom', value: 'Custom', disabled: true }]}
        onChange={(k) => PRESETS[k as string] && onChange(PRESETS[k as string]())} />
      <DatePicker.RangePicker value={value} allowClear={false} format="DD MMM YYYY"
        disabledDate={(d) => d.isAfter(dayjs(), 'day')}
        onChange={(r) => r && r[0] && r[1] && onChange([r[0], r[1]])} />
    </>
  );
}

export const iso = (d: Dayjs) => d.format('YYYY-MM-DD');
