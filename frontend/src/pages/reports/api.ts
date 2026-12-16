import { http } from '@/lib/http';

export type SalesReport = {
  from: string; to: string; branchName: string;
  totals: {
    bills: number; pieces: number; gross: number; discount: number; billed: number; returns: number; returnsTotal: number;
    netSales: number; cost: number; grossProfit: number; marginPercent: number; averageBill: number; voided: number; voidedTotal: number;
  };
  daily: { date: string; bills: number; netSales: number; grossProfit: number; onlineSales: number }[];
  byMethod: { code: string; name: string; amount: number }[];
  byHour: { hour: number; bills: number; sales: number }[];
  topItems: { variantId: number; sku: string; label: string; qtySold: number; qtyReturned: number; netSales: number; grossProfit: number }[];
  byCategory: { name: string; pieces: number; netSales: number; grossProfit: number }[];
  bySalesman: { id: number; name: string; bills: number; sales: number; commission: number }[];
  byCashier: { username: string; name: string | null; bills: number; sales: number; voided: number; returns: number; returnsTotal: number; cashDifference: number }[];
  online: {
    delivered: number; pieces: number; netSales: number; shipping: number; returned: number; returnsTotal: number;
    cost: number; grossProfit: number; open: number; unpaidCod: number; unpaidGateway: number;
  };
  channels: { name: string; orders: number; netSales: number; grossProfit: number }[];
};

export type StatementLine = { accountId: number | null; code: string | null; name: string; amount: number };
export type Statement = {
  kind: 'PROFIT_AND_LOSS' | 'BALANCE_SHEET'; from: string | null; to: string; branchName: string;
  sections: { key: string; title: string; lines: StatementLine[]; total: number }[];
  results: StatementLine[]; balanced: boolean;
};

export type StockReport = {
  branchName: string; totalValue: number; totalPieces: number;
  byCategory: { name: string; pieces: number; value: number; retailValue: number }[];
  slowDays: number;
  slowItems: { variantId: number; sku: string; label: string; pieces: number; value: number; lastSold: string | null }[];
};

export type CustomerOwing = {
  customerId: number; name: string; phone: string | null; owes: number; creditLimit: number; lastBill: string | null; lastPayment: string | null;
};

const branchParam = (b: number | '') => (b === '' ? '' : `&branchId=${b}`);

export const reportsApi = {
  sales: (from: string, to: string) => http.get<SalesReport>(`/reports/sales?from=${from}&to=${to}&top=20`),
  profitAndLoss: (from: string, to: string, branchId: number | '') =>
    http.get<Statement>(`/reports/profit-and-loss?from=${from}&to=${to}${branchParam(branchId)}`),
  balanceSheet: (asOf: string, branchId: number | '') => http.get<Statement>(`/reports/balance-sheet?asOf=${asOf}${branchParam(branchId)}`),
  stock: (slowDays: number) => http.get<StockReport>(`/reports/stock?slowDays=${slowDays}`),
  customersOwing: () => http.get<CustomerOwing[]>('/reports/customers-owing'),
};
