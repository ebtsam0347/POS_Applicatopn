// Footer pinned to the bottom of the sidebar: the branch this session
// works in. Every sale, purchase and stock move lands in this branch.
// With more than one branch it opens a menu to switch.

import { App, Dropdown, Tooltip, type MenuProps } from 'antd';
import { Check, ChevronsUpDown, Store } from 'lucide-react';
import { useAuth } from '@/auth';
import { errorMessage } from '@/lib/api-error';

export function SidebarFooter({ collapsed }: { collapsed: boolean }) {
  const { user, switchBranch } = useAuth();
  const { message } = App.useApp();
  const branch = user?.branch?.name ?? 'No branch';
  const others = user?.branches ?? [];
  const canSwitch = others.length > 1;
  const row = (
    <div
      role={canSwitch ? 'button' : undefined}
      tabIndex={canSwitch ? 0 : undefined}
      style={{
        display: 'flex',
        alignItems: 'center',
        gap: 12,
        height: 40,
        padding: collapsed ? '0 14px' : '0 10px',
        borderRadius: 'var(--app-radius-sm)',
        color: 'var(--app-sidebar-text-muted)',
        cursor: canSwitch ? 'pointer' : undefined,
      }}
    >
      <Store size={16} strokeWidth={1.75} style={{ flexShrink: 0 }} />
      {!collapsed && (
        <span style={{ display: 'flex', flexDirection: 'column', minWidth: 0, lineHeight: 1.25, flex: 1 }}>
          <span style={{ fontSize: 10, letterSpacing: '0.08em', textTransform: 'uppercase' }}>Branch</span>
          <span style={{ fontSize: 13, color: 'var(--app-sidebar-text)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
            {branch}
          </span>
        </span>
      )}
      {!collapsed && canSwitch && <ChevronsUpDown size={14} style={{ flexShrink: 0 }} />}
    </div>
  );
  const items: MenuProps['items'] = others.map((b) => ({
    key: String(b.id),
    label: b.name,
    icon: b.id === user?.branch?.id ? <Check size={14} /> : <span style={{ width: 14, display: 'inline-block' }} />,
  }));
  const onClick: MenuProps['onClick'] = ({ key }) => {
    const id = Number(key);
    if (id === user?.branch?.id) return;
    switchBranch(id).then(
      () => message.success(`Now working in ${others.find((b) => b.id === id)?.name}`),
      (e) => message.error(errorMessage(e)),
    );
  };
  const body = canSwitch
    ? <Dropdown menu={{ items, onClick }} trigger={['click']} placement="topLeft">{row}</Dropdown>
    : row;
  return (
    <div style={{ borderTop: '1px solid var(--app-sidebar-border)', padding: '8px 12px' }}>
      {collapsed ? <Tooltip title={`Branch: ${branch}${canSwitch ? ' (click to switch)' : ''}`} placement="right">{body}</Tooltip> : body}
    </div>
  );
}
