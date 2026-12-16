// Brand mark at the top of the sidebar: the shop's logo (or monogram) + shop name. In rail
// (collapsed) mode only the monogram shows and a Tooltip carries the name.

import { Tooltip } from 'antd';
import { ShopMark } from '@/components/ShopMark';
import { useBranding } from '@/lib/branding';

export const SHOP_NAME = 'Urban Grid';
export const PRODUCT_NAME = 'Point of sale';

export function BrandMark({ collapsed }: { collapsed: boolean }) {
  const b = useBranding();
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
      <ShopMark size={36} />
      {!collapsed && (
        <span style={{ display: 'flex', flexDirection: 'column', minWidth: 0, flex: 1 }}>
          <span style={{ fontSize: 13, fontWeight: 600, color: 'var(--app-sidebar-text-active)', lineHeight: 1.2 }}>
            {b.name}
          </span>
          <span style={{ fontSize: 11, color: 'var(--app-sidebar-text-muted)', lineHeight: 1.3 }}>
            {b.tagline || PRODUCT_NAME}
          </span>
        </span>
      )}
    </div>
  );

  if (collapsed) {
    return (
      <Tooltip title={`${b.name} · ${PRODUCT_NAME}`} placement="right">
        {content}
      </Tooltip>
    );
  }
  return content;
}
