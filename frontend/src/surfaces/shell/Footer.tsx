export function Footer() {
  const env = (import.meta.env.VITE_ENV ?? (import.meta.env.DEV ? 'dev' : 'prod')) as string;
  return (
    <footer
      style={{
        gridArea: 'footer',
        height: 32,
        display: 'flex',
        alignItems: 'center',
        gap: 12,
        padding: '0 20px',
        fontSize: 11,
        color: 'var(--app-footer-text)',
        background: 'var(--app-footer-bg)',
        borderTop: '1px solid var(--app-footer-border)',
      }}
    >
      <span>v0.1.0</span>
      <Sep />
      <span>{env}</span>
      <Sep />
      <span>© Urban Grid {new Date().getFullYear()}</span>
      <div style={{ flex: 1 }} />
      <span>Ctrl + K to search</span>
    </footer>
  );
}

function Sep() {
  return <span style={{ opacity: 0.5 }}>·</span>;
}
