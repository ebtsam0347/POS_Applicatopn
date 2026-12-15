import type { ReactNode } from 'react';
import { Flex, theme as antdTheme, Typography } from 'antd';
import { Barcode, BookOpenCheck, Boxes } from 'lucide-react';
import { useIsDesktop } from '@/lib';
import { Brand } from './Brand';

const { useToken } = antdTheme;

const POINTS = [
  { icon: Barcode, text: 'Scan, bill and print in seconds' },
  { icon: Boxes, text: 'Stock by size and colour, always up to date' },
  { icon: BookOpenCheck, text: 'Every sale posted to proper double-entry books' },
];

/** Sign-in and password screens: brand panel (desktop) beside a quiet form column. */
export function AuthLayout({ children }: { children: ReactNode }) {
  const { token } = useToken();
  const isDesktop = useIsDesktop();
  return (
    <div style={{ minHeight: '100dvh', display: 'grid', gridTemplateColumns: isDesktop ? 'minmax(380px, 44%) 1fr' : '1fr', background: token.colorBgLayout }}>
      {isDesktop && (
        <aside
          style={{
            position: 'relative', overflow: 'hidden', padding: 48, display: 'flex', flexDirection: 'column',
            background: 'var(--app-sidebar-bg)', color: 'var(--app-sidebar-text)',
          }}
        >
          <div
            aria-hidden
            style={{
              position: 'absolute', width: 520, height: 520, right: -180, bottom: -200, borderRadius: '50%',
              background: 'radial-gradient(circle, var(--app-accent-glow), transparent 70%)',
            }}
          />
          <Flex align="center" gap={12}>
            <span
              aria-hidden
              style={{
                width: 40, height: 40, borderRadius: 10, display: 'grid', placeItems: 'center', fontWeight: 700, fontSize: 14,
                background: 'var(--app-sidebar-icon-active)', color: 'var(--app-sidebar-bg)',
              }}
            >
              UG
            </span>
            <span style={{ display: 'flex', flexDirection: 'column', lineHeight: 1.25 }}>
              <span style={{ color: 'var(--app-sidebar-text-active)', fontWeight: 600 }}>Urban Grid</span>
              <span style={{ fontSize: 12, color: 'var(--app-sidebar-text-muted)' }}>Point of sale</span>
            </span>
          </Flex>
          <div style={{ marginTop: 'auto', position: 'relative' }}>
            <div style={{ fontSize: 11, letterSpacing: '0.08em', textTransform: 'uppercase', color: 'var(--app-sidebar-text-muted)' }}>
              Shop counter · Stock · Accounts
            </div>
            <div style={{ fontSize: 32, lineHeight: 1.2, fontWeight: 600, color: 'var(--app-sidebar-text-active)', margin: '10px 0 28px', maxWidth: 420 }}>
              Run the whole shop from one simple screen.
            </div>
            <Flex vertical gap={14}>
              {POINTS.map((p) => (
                <Flex key={p.text} align="center" gap={12}>
                  <p.icon size={18} strokeWidth={1.75} color="var(--app-sidebar-icon-active)" />
                  <span style={{ fontSize: 14 }}>{p.text}</span>
                </Flex>
              ))}
            </Flex>
          </div>
        </aside>
      )}
      <Flex align="center" justify="center" style={{ padding: 24 }}>
        <div style={{ width: '100%', maxWidth: 400 }}>
          {!isDesktop && <div style={{ marginBottom: 28 }}><Brand /></div>}
          {children}
          <Typography.Text type="secondary" style={{ display: 'block', marginTop: 32, fontSize: 12 }}>
            Trouble signing in? Ask the shop owner to reset your password.
          </Typography.Text>
        </div>
      </Flex>
    </div>
  );
}
