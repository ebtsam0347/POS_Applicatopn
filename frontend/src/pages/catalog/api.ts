export type Category = { id: number; name: string; active: boolean };

export type Variant = {
  id: number;
  sku: string;
  barcode: string;
  size: string;
  colour: string;
  price: number;
  reorderLevel: number;
  active: boolean;
  onShopify: boolean;
  version: number;
};

export type Product = {
  id: number;
  articleCode: string;
  name: string;
  categoryId: number | null;
  categoryName: string | null;
  season: string | null;
  description: string | null;
  active: boolean;
  onShopify: boolean;
  variants: Variant[];
};

export type ProductSummary = {
  id: number;
  articleCode: string;
  name: string;
  categoryName: string | null;
  season: string | null;
  active: boolean;
  variantCount: number;
  minPrice: number | null;
  maxPrice: number | null;
};

export type VariantLookup = {
  variantId: number;
  productId: number;
  articleCode: string;
  productName: string;
  size: string;
  colour: string;
  sku: string;
  barcode: string;
  price: number;
  active: boolean;
};

export type ImportResult = {
  dryRun: boolean;
  rowsRead: number;
  productsCreated: number;
  productsUpdated: number;
  variantsCreated: number;
  variantsUpdated: number;
  pricesChanged: number;
  errors: { row: number; message: string }[];
};

export function optionsLabel(v: { colour: string; size: string }): string {
  return [v.colour, v.size].filter(Boolean).join(' / ') || 'One size';
}
