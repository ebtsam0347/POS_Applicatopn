export type Account = {
  id: number;
  code: string;
  name: string;
  type: 'ASSET' | 'LIABILITY' | 'EQUITY' | 'INCOME' | 'EXPENSE';
  normalSide: 'DEBIT' | 'CREDIT';
  parentId: number | null;
  postable: boolean;
  systemKey: string | null;
  active: boolean;
  balance: number;
};

export type EntryLine = {
  lineNo: number;
  accountId: number;
  accountCode: string;
  accountName: string;
  debit: number;
  credit: number;
  partyType: string | null;
  partyId: number | null;
  memo: string | null;
};

export type JournalEntry = {
  id: number;
  entryNo: string;
  entryDate: string;
  branchId: number;
  sourceType: string;
  sourceId: number | null;
  reference: string | null;
  narration: string;
  status: 'POSTED' | 'REVERSED';
  reversalOfId: number | null;
  reversedById: number | null;
  total: number;
  postedAt: string;
  postedBy: string;
  lines: EntryLine[];
};

export type Period = {
  id: number; year: number; month: number; startDate: string; endDate: string;
  status: 'OPEN' | 'CLOSED'; closedAt: string | null; closedBy: string | null;
};

export type PaymentMethod = {
  id: number; code: string; name: string; accountId: number; accountName: string; kind: string;
  sortOrder: number; active: boolean;
};

export const TYPE_LABEL: Record<Account['type'], string> = {
  ASSET: 'Asset', LIABILITY: 'Liability', EQUITY: 'Equity', INCOME: 'Income', EXPENSE: 'Expense',
};

export const SOURCE_LABEL: Record<string, string> = {
  MANUAL: 'Voucher', SALE: 'Sale', SALE_RETURN: 'Return', PURCHASE: 'Purchase', PURCHASE_RETURN: 'Purchase return',
  CUSTOMER_RECEIPT: 'Customer receipt', SUPPLIER_PAYMENT: 'Supplier payment', EXPENSE: 'Expense', OPENING: 'Opening',
};
