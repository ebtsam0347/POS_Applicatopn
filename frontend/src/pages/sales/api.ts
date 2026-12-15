import { http } from '@/lib/http';

export type Shift = {
  id: number; shiftNo: string; branchId: number; cashierName: string; status: 'OPEN' | 'CLOSED';
  openedAt: string; openingCash: number; closedAt: string | null; closedBy: string | null;
  expectedCash: number | null; countedCash: number | null; difference: number | null; closeNote: string | null;
};

export type CashMovement = {
  id: number; movementNo: string; direction: 'IN' | 'OUT'; amount: number; accountId: number; accountName: string;
  reason: string; createdAt: string; createdBy: string;
};

export type ShiftSummary = {
  shift: Shift; bills: number; gross: number; discount: number; total: number;
  byMethod: { code: string; name: string; kind: string; amount: number }[];
  cashSales: number; cashIn: number; cashOut: number; expectedCash: number; movements: CashMovement[];
};

export type PaymentMethodRef = { code: string; name: string; kind: string };

export type Till = {
  shift: Shift | null; branchName: string; paymentMethods: PaymentMethodRef[]; salesmen: { id: number; name: string }[];
  maxDiscountPercent: number; roundTo: number; canOverrideDiscount: boolean; shop: Shop;
  cashAccounts: { id: number; code: string; name: string; type: string }[];
};

export type Shop = { name: string; phone: string; address: string; footer: string };

export type Invoice = {
  id: number; invoiceNo: string; branchId: number; branchName: string; shiftId: number; invoiceDate: string; soldAt: string;
  cashier: string; customerId: number | null; customerName: string | null; customerPhone: string | null;
  salesmanId: number | null; salesmanName: string | null; status: 'POSTED' | 'VOIDED';
  gross: number; discount: number; roundOff: number; total: number; tendered: number; changeDue: number;
  discountApprovedBy: string | null; notes: string | null; journalEntryId: number | null;
  lines: { lineNo: number; variantId: number; sku: string; barcode: string; label: string; qty: number; unitPrice: number;
    discount: number; lineTotal: number }[];
  payments: { methodCode: string; methodName: string; kind: string; amount: number; reference: string | null }[];
  shop: Shop;
};

export type InvoiceSummary = {
  id: number; invoiceNo: string; soldAt: string; cashier: string; customerName: string | null; pieces: number;
  total: number; status: string; paidBy: string | null;
};

export type CheckoutLine = { variantId: number; qty: number; discountAmount?: number; discountPercent?: number };

export type CheckoutRequest = {
  idempotencyKey: string; customerId?: number; salesmanId?: number; lines: CheckoutLine[];
  billDiscountAmount?: number; billDiscountPercent?: number;
  payments: { methodCode: string; amount: number; reference?: string }[];
  overrideToken?: string; notes?: string;
};

export type Customer = { id: number; name: string; phone: string | null; creditLimit: number; active: boolean };

export const salesApi = {
  till: () => http.get<Till>('/sales/till'),
  openShift: (openingCash: number) => http.post<Shift>('/sales/shifts', { openingCash }),
  summary: (id: number) => http.get<ShiftSummary>(`/sales/shifts/${id}/summary`),
  closeShift: (id: number, countedCash: number, note?: string) =>
    http.post<ShiftSummary>(`/sales/shifts/${id}/close`, { countedCash, note }),
  cash: (body: { direction: 'IN' | 'OUT'; amount: number; accountId: number; reason: string }) =>
    http.post<CashMovement>('/sales/shifts/current/cash', body),
  checkout: (body: CheckoutRequest) => http.post<Invoice>('/sales/invoices', body),
  invoice: (id: number) => http.get<Invoice>(`/sales/invoices/${id}`),
  approve: (body: { username: string; password: string; permission: string; action: string; reference?: string }) =>
    http.post<{ overrideToken: string; approvedBy: string; approvedByName: string }>('/auth/override', body),
};

export const MAX_RUPEES = 99_999_999;

/** Same rounding as the server: whole multiples of `step`, half up. */
export function roundTo(exact: number, step: number): number {
  const s = step > 0 ? step : 1;
  return Math.round((exact + 1e-9) / s) * s;
}

export function round2(n: number): number {
  return Math.round((n + Number.EPSILON) * 100) / 100;
}
