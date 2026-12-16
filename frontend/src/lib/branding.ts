import { useQuery } from '@tanstack/react-query';
import { http } from '@/lib/http';

/** What the shop looks like on screens and paper: name, logo and the lines printed under them. */
export type Branding = {
  name: string;
  logo: string;
  tagline: string;
  phone: string;
  address: string;
  taxNo: string;
  website: string;
  social: string;
  footer: string;
  policy: string;
};

export function brandingFrom(s: Record<string, string> | undefined): Branding {
  return {
    name: s?.['shop.name'] || 'Urban Grid',
    logo: s?.['shop.logo'] ?? '',
    tagline: s?.['shop.tagline'] ?? '',
    phone: s?.['shop.phone'] ?? '',
    address: s?.['shop.address'] ?? '',
    taxNo: s?.['shop.tax-no'] ?? '',
    website: s?.['shop.website'] ?? '',
    social: s?.['shop.social'] ?? '',
    footer: s?.['receipt.footer'] ?? '',
    policy: s?.['receipt.policy'] ?? '',
  };
}

/** The shop's branding from settings (any signed-in user may read them); shared with the settings page's query. */
export function useBranding(): Branding {
  const q = useQuery({
    queryKey: ['settings'],
    queryFn: () => http.get<Record<string, string>>('/settings'),
    staleTime: 5 * 60_000,
  });
  return brandingFrom(q.data);
}

/** Two letters for a mark when there is no logo yet. */
export function monogram(name: string): string {
  const words = name.trim().split(/\s+/).filter(Boolean);
  return ((words[0]?.[0] ?? 'S') + (words[1]?.[0] ?? words[0]?.[1] ?? '')).toUpperCase();
}

/** Highest length the server takes for a logo (see SettingsService.LOGO_MAX). */
const LOGO_MAX = 400_000;

/**
 * Shrinks a picked image to fit 480 × 240 and returns it as a PNG data URL (WebP if the PNG
 * is still too large), so the logo stays small enough to keep in settings and load fast.
 */
export async function shrinkLogo(file: File): Promise<string> {
  const url = URL.createObjectURL(file);
  try {
    const img = await new Promise<HTMLImageElement>((resolve, reject) => {
      const i = new Image();
      i.onload = () => resolve(i);
      i.onerror = () => reject(new Error('This file is not a picture the browser can open.'));
      i.src = url;
    });
    const scale = Math.min(1, 480 / img.naturalWidth, 240 / img.naturalHeight);
    const w = Math.max(1, Math.round(img.naturalWidth * scale));
    const h = Math.max(1, Math.round(img.naturalHeight * scale));
    const canvas = document.createElement('canvas');
    canvas.width = w;
    canvas.height = h;
    const ctx = canvas.getContext('2d');
    if (!ctx) throw new Error('Could not read the picture.');
    ctx.imageSmoothingQuality = 'high';
    ctx.drawImage(img, 0, 0, w, h);
    let out = canvas.toDataURL('image/png');
    if (out.length > LOGO_MAX) out = canvas.toDataURL('image/webp', 0.9);
    if (out.length > LOGO_MAX) throw new Error('The picture is too detailed. Use a simpler logo file.');
    return out;
  } finally {
    URL.revokeObjectURL(url);
  }
}
