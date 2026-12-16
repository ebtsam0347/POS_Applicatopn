import { monogram, useBranding } from '@/lib/branding';

/**
 * The shop's logo on a white tile (so any logo reads on light or dark chrome), or its
 * monogram on the accent gradient while no logo is set.
 */
export function ShopMark({ size = 36, logo, name }: { size?: number; logo?: string; name?: string }) {
  const b = useBranding();
  const src = logo ?? b.logo;
  const label = name ?? b.name;
  if (src) {
    return (
      <span aria-hidden style={{
        width: size, height: size, borderRadius: Math.round(size * 0.24), flexShrink: 0, display: 'grid', placeItems: 'center',
        background: '#fff', padding: Math.max(2, Math.round(size * 0.08)), boxSizing: 'border-box',
        boxShadow: '0 0 0 1px rgba(0,0,0,0.06)',
      }}>
        <img src={src} alt="" style={{ maxWidth: '100%', maxHeight: '100%', objectFit: 'contain', display: 'block' }} />
      </span>
    );
  }
  return (
    <span aria-hidden style={{
      width: size, height: size, borderRadius: Math.round(size * 0.24), flexShrink: 0, display: 'grid', placeItems: 'center',
      fontWeight: 700, fontSize: Math.round(size * 0.36), letterSpacing: '0.03em', color: 'var(--app-on-accent-fg)',
      background: 'linear-gradient(135deg, var(--app-accent-grad-from), var(--app-accent-grad-to))',
    }}>{monogram(label)}</span>
  );
}
