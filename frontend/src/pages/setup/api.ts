import { http } from '@/lib/http';
import type { JournalEntry } from '../accounts/api';

export type OpeningStatus = {
  entries: { journalEntryId: number; entryNo: string; date: string; kind: string; narration: string; total: number; status: string }[];
  openingStockValue: number;
  openingEquityBalance: number;
  openingEquityAccountId: number;
};

export type OpeningRequest = {
  date: string;
  accounts: { accountId: number; debit: number; credit: number }[];
  suppliers: { partyId: number; amount: number }[];
  customers: { partyId: number; amount: number }[];
  note?: string;
};

export type Year = {
  label: string; startDate: string; endDate: string; status: 'OPEN' | 'READY' | 'CLOSED';
  income: number; expenses: number; profit: number; drawings: number;
  yearEndId: number | null; journalEntryNo: string | null; closedBy: string | null; closedAt: string | null; lastMonthOpen: boolean;
};

export type Readiness = {
  done: number; total: number;
  checks: { key: string; title: string; status: 'DONE' | 'TODO' | 'WARN'; detail: string; link: string }[];
};

export const setupApi = {
  opening: () => http.get<OpeningStatus>('/setup/opening'),
  postOpening: (r: OpeningRequest) => http.post<JournalEntry>('/setup/opening', r),
  moveToCapital: (date: string) => http.post<JournalEntry>('/setup/opening/move-to-capital', { date }),
  years: () => http.get<Year[]>('/setup/years'),
  closeYear: (start: string) => http.post<Year>(`/setup/years/${start}/close`, {}),
  undoYear: (start: string, reason: string) => http.post<Year>(`/setup/years/${start}/undo`, { reason }),
  readiness: () => http.get<Readiness>('/setup/readiness'),
};

/** Accounts that get their opening balance on another screen (mirrors the backend). */
export const NOT_HERE = new Set(['INVENTORY', 'INVENTORY_TRANSIT', 'ACCOUNTS_RECEIVABLE', 'ACCOUNTS_PAYABLE', 'OPENING_BALANCE', 'RETAINED_EARNINGS']);
