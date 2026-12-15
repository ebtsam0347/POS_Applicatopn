// Static (no-backend) entries of the command palette: create-actions and
// every page the user can open. Pure, so it is easy to test.

import { CornerDownRight, type LucideIcon } from 'lucide-react';
import { canDo, type AppAbility } from '@/auth';
import { filterByAbility } from './Sidebar/nav-ability';
import { navGroups, type NavGroup, type NavItem } from './nav-config';
import { CREATE_ACTIONS } from './Topbar/QuickActions';

export type PaletteGroup = 'Recent' | 'Quick actions' | 'Navigate' | 'Products';

export interface PaletteEntry {
  key: string;
  label: string;
  hint?: string;
  icon: LucideIcon;
  group: PaletteGroup;
  to: string;
}

export function buildPaletteEntries(ability: AppAbility): PaletteEntry[] {
  const quick: PaletteEntry[] = CREATE_ACTIONS.filter((a) => canDo(ability, a.permission)).map((a) => ({
    key: `qa-${a.key}`,
    label: a.label,
    icon: a.icon,
    group: 'Quick actions',
    to: a.to,
  }));
  const nav = navGroups.flatMap((group) => flattenLeaves(filterByAbility(group.items, ability), group));
  return [...quick, ...nav];
}

function flattenLeaves(items: NavItem[], group: NavGroup): PaletteEntry[] {
  const out: PaletteEntry[] = [];
  const visit = (item: NavItem, inheritedIcon?: LucideIcon) => {
    const icon = item.icon ?? inheritedIcon ?? CornerDownRight;
    if (item.to) {
      out.push({ key: `nav-${item.key}`, label: item.label, icon, group: 'Navigate', hint: group.label, to: item.to });
    }
    item.children?.forEach((c) => visit(c, icon));
  };
  items.forEach((i) => visit(i));
  return out;
}
