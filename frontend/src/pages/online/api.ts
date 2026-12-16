import { http } from '@/lib/http';

export type OrderStatus = 'OPEN' | 'FULFILLED' | 'CANCELLED' | 'RETURNED';

export type OnlineOrder = {
  id: number; orderName: string; status: OrderStatus; paymentKind: 'COD' | 'PREPAID'; customerName: string | null;
  city: string | null; total: number; pieces: number; placedAt: string; fulfilledAt: string | null; saleNo: string | null;
  attention: string | null;
};

export type OnlineOrderDetail = {
  order: OnlineOrder; gateway: string | null; phone: string | null; address: string | null; financialStatus: string | null;
  fulfillmentStatus: string | null; subtotal: number; discount: number; shipping: number; costTotal: number;
  cancelledAt: string | null; returnedAt: string | null; saleEntryNo: string | null; returnEntryNo: string | null;
  lines: { id: number; variantId: number | null; sku: string | null; title: string; qty: number; unitPrice: number; discount: number; costTotal: number | null }[];
};

export type OrdersPage = {
  items: OnlineOrder[]; total: number;
  counts: { open: number; fulfilled: number; cancelled: number; returned: number; attention: number };
};

export type SyncRun = { id: number; kind: 'STOCK' | 'ORDERS'; startedAt: string; finishedAt: string; ok: boolean; changed: number; message: string | null };

export type SyncStatus = {
  configured: boolean; shopDomain: string | null; enabled: boolean; locationId: string; branchId: number;
  linkedVariants: number; pushedVariants: number; openOrders: number; needsAttention: number;
  lastStock: SyncRun | null; lastOrders: SyncRun | null; recent: SyncRun[];
};

export type RunResult = { ok: boolean; changed: number; message: string };

export const onlineApi = {
  orders: (status: string, q: string, page: number) =>
    http.get<OrdersPage>(`/online/orders?status=${status}&q=${encodeURIComponent(q)}&page=${page}&size=25`),
  order: (id: number) => http.get<OnlineOrderDetail>(`/online/orders/${id}`),
  status: () => http.get<SyncStatus>('/online/sync'),
  locations: () => http.get<{ id: string; name: string; active: boolean }[]>('/online/sync/locations'),
  saveSettings: (s: { enabled: boolean; locationId: string; branchId?: number }) => http.put<SyncStatus>('/online/sync/settings', s),
  pushStock: (all: boolean) => http.post<RunResult>(`/online/sync/stock?all=${all}`, {}),
  pullOrders: () => http.post<RunResult>('/online/sync/orders', {}),
};

export const STATUS_LABEL: Record<OrderStatus, string> = {
  OPEN: 'To pack', FULFILLED: 'Delivered', CANCELLED: 'Cancelled', RETURNED: 'Returned',
};

export type SettlementKind = 'COD' | 'GATEWAY';

export type Outstanding = {
  kind: SettlementKind; total: number; count: number; olderThan7Days: number;
  orders: { orderId: number; orderName: string; customerName: string | null; city: string | null; total: number; fulfilledAt: string; days: number }[];
};

export type Settlement = {
  id: number; settlementNo: string; kind: SettlementKind; payer: string; settledOn: string; accountName: string;
  ordersTotal: number; charges: number; received: number; reference: string | null; orders: number; entryNo: string | null;
  createdBy: string; createdAt: string;
};

export const settlementApi = {
  outstanding: (kind: SettlementKind) => http.get<Outstanding>(`/online/settlements/outstanding?kind=${kind}`),
  list: (kind: SettlementKind) => http.get<Settlement[]>(`/online/settlements?kind=${kind}`),
  settle: (r: { kind: SettlementKind; payer: string; date: string; accountId: number; orderIds: number[]; charges: number; reference?: string }) =>
    http.post<Settlement>('/online/settlements', r),
};
