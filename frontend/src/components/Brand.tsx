import { Flex, theme as antdTheme, Typography } from 'antd';

const { useToken } = antdTheme;

/** Shop mark for screens outside the app shell (sign-in, password change). */
export function Brand({ name = 'Urban Grid', tagline = 'Point of sale' }: { name?: string; tagline?: string }) {
  const { token } = useToken();
  return (
    <Flex align="center" gap={12}>
      <div
        aria-hidden
        style={{
          width: 40, height: 40, borderRadius: 10, display: 'grid', placeItems: 'center',
          background: `linear-gradient(135deg, var(--app-accent-grad-from), var(--app-accent-grad-to))`,
          color: 'var(--app-on-accent-fg)', fontWeight: 700, fontSize: 14, letterSpacing: '0.04em',
          boxShadow: `0 6px 16px var(--app-accent-glow)`,
        }}
      >
        UG
      </div>
      <Flex vertical style={{ lineHeight: 1.2 }}>
        <Typography.Text strong style={{ fontSize: 15, color: token.colorTextHeading }}>{name}</Typography.Text>
        <Typography.Text type="secondary" style={{ fontSize: 12 }}>{tagline}</Typography.Text>
      </Flex>
    </Flex>
  );
}
