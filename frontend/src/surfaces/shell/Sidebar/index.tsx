// Sidebar layout shell: the <aside> chrome (width animation, background,
// border), BrandMark + SidebarFooter, ArrowUp/Down keyboard nav across rows,
// and permission-aware filtering of the nav groups.

import { useRef, type KeyboardEvent } from 'react';
import { useAbility } from '@/auth';
import { navGroups, type NavItem } from '../nav-config';
import { SidebarFooter } from './SidebarFooter';
import { SidebarRow } from './SidebarRow';
import { SidebarSection } from './SidebarSection';
import { BrandMark } from './BrandMark';
import { filterByAbility } from './nav-ability';

interface SidebarProps {
  collapsed: boolean;
  activeKey: string;
  onSelect: (key: string) => void;
  /** 'rail' is the inline desktop sidebar (default); 'drawer' renders inside the mobile Drawer. */
  variant?: 'rail' | 'drawer';
}

export function Sidebar({ collapsed, activeKey, onSelect, variant = 'rail' }: SidebarProps) {
  const navRef = useRef<HTMLElement>(null);
  const ability = useAbility();

  const visibleGroups = navGroups
    .map((g) => ({ ...g, items: filterByAbility(g.items, ability) }))
    .filter((g) => g.items.length > 0);

  const onNavKeyDown = (e: KeyboardEvent<HTMLElement>) => {
    if (e.key !== 'ArrowDown' && e.key !== 'ArrowUp') return;
    const buttons = Array.from(
      navRef.current?.querySelectorAll<HTMLButtonElement>('button[data-nav-row]') ?? [],
    ).filter((b) => !b.disabled && !b.closest('[data-section-collapsed="true"]'));
    if (buttons.length === 0) return;
    const idx = buttons.findIndex((b) => b === document.activeElement);
    e.preventDefault();
    const next =
      e.key === 'ArrowDown'
        ? buttons[(idx + 1 + buttons.length) % buttons.length]
        : buttons[(idx - 1 + buttons.length) % buttons.length];
    next?.focus();
  };

  const isDrawer = variant === 'drawer';

  return (
    <aside
      style={{
        gridArea: isDrawer ? undefined : 'sidebar',
        width: isDrawer ? '100%' : collapsed ? 72 : 256,
        height: isDrawer ? '100%' : undefined,
        background: 'var(--app-sidebar-bg)',
        color: 'var(--app-sidebar-text)',
        borderRight: isDrawer ? 'none' : '1px solid var(--app-sidebar-border)',
        display: 'flex',
        flexDirection: 'column',
        transition: 'width var(--app-transition-normal)',
        overflow: 'hidden',
      }}
    >
      <BrandMark collapsed={collapsed} />
      <nav
        ref={navRef}
        aria-label="Main"
        className="no-scrollbar"
        onKeyDown={onNavKeyDown}
        style={{ flex: 1, overflowY: 'auto', padding: '8px 12px' }}
      >
        {visibleGroups.map((g) =>
          collapsed ? (
            // Rail layout: no group headers to fold, so render rows flat.
            <ul
              key={g.key}
              style={{ listStyle: 'none', margin: '0 0 16px', padding: 0, display: 'flex', flexDirection: 'column', gap: 2 }}
            >
              {g.items.map((item: NavItem) => (
                <SidebarRow key={item.key} item={item} collapsed={collapsed} activeKey={activeKey} onSelect={onSelect} />
              ))}
            </ul>
          ) : (
            <SidebarSection key={g.key} group={g} activeKey={activeKey} onSelect={onSelect} />
          ),
        )}
      </nav>
      <SidebarFooter collapsed={collapsed} />
    </aside>
  );
}
