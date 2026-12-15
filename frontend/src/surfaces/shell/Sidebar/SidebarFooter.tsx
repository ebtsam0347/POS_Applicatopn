// Footer pinned to the bottom of the sidebar: the branch this session
// works in. Every sale, purchase and stock move lands in this branch.

import { Tooltip } from 'antd';
import { Store } from 'lucide-react';
import { useAuth } from '@/auth';

export function SidebarFooter({ collapsed }: { collapsed: boolean }) {
  const { user } = useAuth();
  const branch = user?.branch?.name ?? 'No branch';
  const row = (
    <div
      style={{
        display: 'flex',
        alignItems: 'center',
        gap: 12,
        height: 40,
        padding: collapsed ? '0 14px' : '0 10px',
        borderRadius: 'var(--app-radius-sm)',
        color: 'var(--app-sidebar-text-muted)',
      }}
    >
      <Store size={16} strokeWidth={1.75} style={{ flexShrink: 0 }} />
      {!collapsed && (
        <span style={{ display: 'flex', flexDirection: 'column', minWidth: 0, lineHeight: 1.25 }}>
          <span style={{ fontSize: 10, letterSpacing: '0.08em', textTransform: 'uppercase' }}>Branch</span>
          <span style={{ fontSize: 13, color: 'var(--app-sidebar-text)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
            {branch}
          </span>
        </span>
      )}
    </div>
  );
  return (
    <div style={{ borderTop: '1px solid var(--app-sidebar-border)', padding: '8px 12px' }}>
      {collapsed ? <Tooltip title={`Branch: ${branch}`} placement="right">{row}</Tooltip> : row}
    </div>
  );
}
