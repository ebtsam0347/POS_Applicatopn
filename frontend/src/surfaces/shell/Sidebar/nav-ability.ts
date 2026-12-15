// Pure helpers shared across the sidebar, palette and breadcrumb. No React.
//
//   filterByAbility — strip rows the user has no permission for. A parent
//     survives only while it still has visible children or its own route.
//   isItemActive    — true if a row is the active one or holds it.

import { canDo, type AppAbility } from '@/auth';
import type { NavItem } from '../nav-config';

export function filterByAbility(items: NavItem[], ability: AppAbility): NavItem[] {
  return items
    .map((item) => {
      const allowed = !item.permission || canDo(ability, item.permission);
      if (item.children) {
        const kids = filterByAbility(item.children, ability);
        if (kids.length > 0) return { ...item, children: kids };
        return item.to && allowed ? { ...item, children: kids } : null;
      }
      return allowed ? item : null;
    })
    .filter((x): x is NavItem => x !== null);
}

export function isItemActive(item: NavItem, activeKey: string): boolean {
  if (item.key === activeKey) return true;
  return !!item.children?.some((c) => isItemActive(c, activeKey));
}
