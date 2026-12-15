// User pill in the topbar's right corner: name + role + initials avatar.
// Click opens the account menu. In compact (mobile) mode only the avatar shows.

import { Avatar, Dropdown, theme as antdTheme, type MenuProps } from 'antd';
import { useNavigate } from '@tanstack/react-router';
import { KeyRound, LogOut, MonitorSmartphone, UserRound } from 'lucide-react';
import { useAuth } from '@/auth';

const { useToken } = antdTheme;

const ROLE_LABELS: Record<string, string> = {
  ADMIN: 'Admin',
  MANAGER: 'Manager',
  CASHIER: 'Cashier',
  STOCK_KEEPER: 'Stock keeper',
  ACCOUNTANT: 'Accountant',
};
const ROLE_ORDER = ['ADMIN', 'MANAGER', 'ACCOUNTANT', 'STOCK_KEEPER', 'CASHIER'];

export function initialsFrom(name: string): string {
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return '?';
  if (parts.length === 1) return parts[0]!.slice(0, 2).toUpperCase();
  return (parts[0]![0]! + parts[parts.length - 1]![0]!).toUpperCase();
}

export function primaryRoleLabel(roles: readonly string[]): string {
  for (const code of ROLE_ORDER) if (roles.includes(code)) return ROLE_LABELS[code] ?? code;
  const first = roles[0];
  return first ? (ROLE_LABELS[first] ?? first.charAt(0) + first.slice(1).toLowerCase().replace('_', ' ')) : 'Staff';
}

const items: MenuProps['items'] = [
  { key: 'account', label: 'My account', icon: <UserRound size={14} strokeWidth={1.75} /> },
  { key: 'password', label: 'Change password', icon: <KeyRound size={14} strokeWidth={1.75} /> },
  { key: 'devices', label: 'Signed-in devices', icon: <MonitorSmartphone size={14} strokeWidth={1.75} /> },
  { type: 'divider' },
  { key: 'signout', label: 'Sign out', icon: <LogOut size={14} strokeWidth={1.75} />, danger: true },
];

export function UserMenu({ compact }: { compact?: boolean }) {
  const { token } = useToken();
  const auth = useAuth();
  const navigate = useNavigate();

  const fullName = auth.user?.fullName ?? '…';
  const role = auth.user ? primaryRoleLabel(auth.user.roles) : '';

  const onClick: MenuProps['onClick'] = ({ key }) => {
    if (key === 'signout') {
      void (async () => {
        await auth.logout();
        void navigate({ to: '/login', search: {}, replace: true });
      })();
    } else {
      void navigate({ to: '/account' });
    }
  };

  return (
    <Dropdown menu={{ items, onClick }} trigger={['click']} placement="bottomRight">
      <button
        type="button"
        aria-label="Account menu"
        style={{
          display: 'flex',
          alignItems: 'center',
          gap: 10,
          background: 'transparent',
          border: 'none',
          cursor: 'pointer',
          color: 'var(--app-topbar-text)',
          padding: compact ? 0 : '4px 4px 4px 8px',
          borderRadius: 'var(--app-radius-full)',
        }}
      >
        {!compact && (
          <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'flex-end', minWidth: 0 }}>
            <span style={{ fontSize: 13, fontWeight: 500, lineHeight: 1.2, maxWidth: 180, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
              {fullName}
            </span>
            <span style={{ fontSize: 11, color: 'var(--app-topbar-text-muted)', lineHeight: 1.2 }}>{role}</span>
          </div>
        )}
        <Avatar size={32} style={{ background: token.colorPrimary, color: token.colorBgContainer }}>
          {auth.user ? initialsFrom(fullName) : '·'}
        </Avatar>
      </button>
    </Dropdown>
  );
}
