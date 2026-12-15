// Brand mark at the top of the sidebar: UG monogram + shop name. In rail
// (collapsed) mode only the monogram shows and a Tooltip carries the name.

import { Tooltip } from 'antd';

export const SHOP_NAME = 'Urban Grid';
export const PRODUCT_NAME = 'Point of sale';

export function BrandMark({ collapsed }: { collapsed: boolean }) {
  const content = (
    <div
      style={{
        height: 64,
        width: '100%',
        display: 'flex',
        alignItems: 'center',
        gap: 12,
        padding: collapsed ? '0 18px' : '0 16px',
        borderBottom: '1px solid var(--app-sidebar-border)',
        color: 'inherit',
      }}
    >
      <span
        aria-hidden="true"
        style={{
          width: 36,
          height: 36,
          borderRadius: 'var(--app-radius-sm)',
          flexShrink: 0,
          display: 'inline-flex',
          alignItems: 'center',
          justifyContent: 'center',
          background: 'var(--app-sidebar-icon-active)',
          color: 'var(--app-sidebar-bg)',
          fontSize: 13,
          fontWeight: 700,
          letterSpacing: '0.04em',
        }}
      >
        UG
      </span>
      {!collapsed && (
        <span style={{ display: 'flex', flexDirection: 'column', minWidth: 0, flex: 1 }}>
          <span style={{ fontSize: 13, fontWeight: 600, color: 'var(--app-sidebar-text-active)', lineHeight: 1.2 }}>
            {SHOP_NAME}
          </span>
          <span style={{ fontSize: 11, color: 'var(--app-sidebar-text-muted)', lineHeight: 1.3 }}>
            {PRODUCT_NAME}
          </span>
        </span>
      )}
    </div>
  );

  if (collapsed) {
    return (
      <Tooltip title={`${SHOP_NAME} · ${PRODUCT_NAME}`} placement="right">
        {content}
      </Tooltip>
    );
  }
  return content;
}
