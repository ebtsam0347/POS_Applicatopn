import {
  Banknote, BookUser, CreditCard, Dumbbell, Landmark, Layers, Ruler, Scissors, Shirt, Smartphone, Snowflake, Sparkles,
  Tag, Ticket, type LucideIcon,
} from 'lucide-react';

/**
 * Each category gets a hue and an icon so the tabs, tiles and bill lines can be told apart
 * at a glance. Hues are set in each theme's own range: deep enough for text on light paper.
 */
const HUES = ['#9A2D2A', '#0F766E', '#B45309', '#4338CA', '#BE185D', '#4D7C0F', '#0369A1', '#7C3AED'];
const ICONS: [RegExp, LucideIcon][] = [
  [/t-?shirt|polo|tee/i, Shirt],
  [/shirt/i, Shirt],
  [/jacket|coat|blazer/i, Layers],
  [/sweat|jumper|hood|knit/i, Snowflake],
  [/jean|denim/i, Scissors],
  [/trouser|pant|chino|short/i, Ruler],
  [/track|sport|gym/i, Dumbbell],
  [/new|season/i, Sparkles],
];

export function categoryLook(name: string | null | undefined): { color: string; Icon: LucideIcon } {
  if (!name) return { color: '#6B6157', Icon: Tag };
  let h = 0;
  for (const ch of name.toLowerCase()) h = (h * 31 + ch.charCodeAt(0)) >>> 0;
  const Icon = ICONS.find(([re]) => re.test(name))?.[1] ?? Tag;
  return { color: HUES[h % HUES.length], Icon };
}

/** Each way to pay keeps one icon and hue everywhere on the till. */
export const METHOD_LOOK: Record<string, { Icon: LucideIcon; color: string }> = {
  CASH: { Icon: Banknote, color: '#15803D' },
  CARD: { Icon: CreditCard, color: '#4338CA' },
  WALLET: { Icon: Smartphone, color: '#BE185D' },
  BANK: { Icon: Landmark, color: '#0369A1' },
  CREDIT: { Icon: BookUser, color: '#B45309' },
  STORE_CREDIT: { Icon: Ticket, color: '#7C3AED' },
};

/** A best guess at a colour name's swatch; unknown names get a neutral grey. */
export function swatch(name: string): string {
  const n = name.toLowerCase();
  const map: [string, string][] = [
    ['black', '#1a1714'], ['white', '#ffffff'], ['off white', '#f4efe4'], ['cream', '#f1e7d0'], ['navy', '#1e2a4a'],
    ['blue', '#2f5d9f'], ['sky', '#7fb3e0'], ['red', '#b3261e'], ['maroon', '#6d1f1c'], ['green', '#2f6b3a'],
    ['olive', '#6b6b2f'], ['grey', '#8a8a8a'], ['gray', '#8a8a8a'], ['charcoal', '#3a3a3a'], ['brown', '#6b4428'],
    ['beige', '#d8c3a0'], ['khaki', '#b8a06a'], ['camel', '#c19a6b'], ['pink', '#e59bb0'], ['purple', '#6b3fa0'],
    ['yellow', '#e5c33a'], ['mustard', '#c9a227'], ['orange', '#d9752a'], ['teal', '#127a72'],
  ];
  return map.find(([k]) => n.includes(k))?.[1] ?? '#c9c2b6';
}
