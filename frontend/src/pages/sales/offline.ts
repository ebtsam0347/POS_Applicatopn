import { useCallback, useEffect, useRef, useState } from 'react';
import dayjs from 'dayjs';
import { ApiError, http } from '@/lib/http';
import type { VariantLookup } from '../catalog/api';
import type { CheckoutRequest, Invoice } from './api';

/**
 * Selling without the server. When the till can't reach it, a cash, card or wallet
 * sale is kept in this browser with the moment it happened and its own number
 * (OFF-<user>-0001) and the receipt says so. A queue sends kept sales in order as
 * soon as the server answers again; each keeps its idempotency key, so a sale that
 * reached the server before the answer was lost is never made twice. Scanning uses a
 * copy of the catalog the till refreshes while online.
 *
 * Keep the till page open while offline: a page reload needs the server to sign in.
 */

/** Network down, or the web server is up but the backend isn't. */
export function isOffline(e: unknown): boolean {
  if (e instanceof ApiError) return e.status === 502 || e.status === 503 || e.status === 504;
  return e instanceof TypeError || (e instanceof Error && e.name === 'TypeError');
}

// ---------------------------------------------------------------- catalog copy

type CatalogCopy = { savedAt: string; items: VariantLookup[] };
const catalogKey = (branchId: number) => `pos.catalog.${branchId}`;

function readCatalog(branchId: number): CatalogCopy | null {
  try {
    const raw = localStorage.getItem(catalogKey(branchId));
    return raw ? (JSON.parse(raw) as CatalogCopy) : null;
  } catch {
    return null;
  }
}

/** Fetches the catalog for the till's offline copy every 30 minutes while online. */
export function useCatalogCopy(branchId: number | undefined) {
  const [savedAt, setSavedAt] = useState<string | null>(() => (branchId ? readCatalog(branchId)?.savedAt ?? null : null));
  useEffect(() => {
    if (!branchId) return;
    let stop = false;
    const refresh = async () => {
      try {
        const items = await http.get<VariantLookup[]>('/sales/till/catalog');
        const copy: CatalogCopy = { savedAt: new Date().toISOString(), items };
        try {
          localStorage.setItem(catalogKey(branchId), JSON.stringify(copy));
        } catch {
          return; // storage full or blocked: the till still works online
        }
        if (!stop) setSavedAt(copy.savedAt);
      } catch {
        // offline: keep the copy we have
      }
    };
    const last = readCatalog(branchId)?.savedAt;
    if (!last || dayjs().diff(dayjs(last), 'minute') >= 30) void refresh();
    const t = window.setInterval(() => void refresh(), 30 * 60_000);
    return () => { stop = true; window.clearInterval(t); };
  }, [branchId]);
  return savedAt;
}

/** Barcode, SKU or article code in the offline copy. */
export function lookupOffline(branchId: number, code: string): VariantLookup | null {
  const c = readCatalog(branchId);
  if (!c) return null;
  const k = code.trim().toUpperCase();
  return c.items.find((i) => i.barcode === code.trim() || i.sku.toUpperCase() === k)
    ?? c.items.find((i) => i.articleCode.toUpperCase() === k) ?? null;
}

// ---------------------------------------------------------------- queue

export type QueuedSale = {
  ref: string;
  request: CheckoutRequest;
  receipt: Invoice;
  error?: string;
};

const queueKey = (userId: number) => `pos.offline.${userId}`;
const seqKey = (userId: number) => `pos.offline.seq.${userId}`;
const CHANGED = 'pos-offline-changed';

export function readQueue(userId: number): QueuedSale[] {
  try {
    const raw = localStorage.getItem(queueKey(userId));
    return raw ? (JSON.parse(raw) as QueuedSale[]) : [];
  } catch {
    return [];
  }
}

function writeQueue(userId: number, q: QueuedSale[]) {
  localStorage.setItem(queueKey(userId), JSON.stringify(q));
  window.dispatchEvent(new Event(CHANGED));
}

export function nextOfflineRef(userId: number): string {
  const n = Number(localStorage.getItem(seqKey(userId)) ?? '0') + 1;
  localStorage.setItem(seqKey(userId), String(n));
  return `OFF-${userId}-${String(n).padStart(4, '0')}`;
}

/** Keeps a sale to send later. Throws if the browser can't store it (the cashier must then write it down). */
export function keepSale(userId: number, sale: QueuedSale) {
  writeQueue(userId, [...readQueue(userId), sale]);
}

export function dropSale(userId: number, ref: string) {
  writeQueue(userId, readQueue(userId).filter((s) => s.ref !== ref));
}

/**
 * The till's queue: how many are waiting, whether the server answers, and a send
 * that runs every 20 seconds and when the browser says it is back online.
 */
export function useOfflineQueue(userId: number | undefined, onSent?: (inv: Invoice, ref: string) => void) {
  const [queue, setQueue] = useState<QueuedSale[]>(() => (userId ? readQueue(userId) : []));
  const [online, setOnline] = useState(true);
  const [sending, setSending] = useState(false);
  const busy = useRef(false);

  useEffect(() => {
    if (!userId) return;
    const sync = () => setQueue(readQueue(userId));
    window.addEventListener(CHANGED, sync);
    window.addEventListener('storage', sync);
    return () => { window.removeEventListener(CHANGED, sync); window.removeEventListener('storage', sync); };
  }, [userId]);

  const sendNow = useCallback(async () => {
    if (!userId || busy.current) return;
    busy.current = true;
    setSending(true);
    try {
      for (const s of readQueue(userId)) {
        try {
          const inv = await http.post<Invoice>('/sales/invoices', s.request);
          dropSale(userId, s.ref);
          setOnline(true);
          onSent?.(inv, s.ref);
        } catch (e) {
          if (isOffline(e)) { setOnline(false); return; }
          // The server said no (e.g. shift closed, month closed): keep it, show why, try the rest.
          writeQueue(userId, readQueue(userId).map((x) => (x.ref === s.ref
            ? { ...x, error: e instanceof Error ? e.message : 'Refused' } : x)));
        }
      }
    } finally {
      busy.current = false;
      setSending(false);
    }
  }, [userId, onSent]);

  // Are we online? A cheap call every 20 s; then send whatever is waiting.
  useEffect(() => {
    if (!userId) return;
    let stop = false;
    const tick = async () => {
      try {
        await http.get('/sales/shifts/current');
        if (stop) return;
        setOnline(true);
        if (readQueue(userId).some((s) => !s.error)) void sendNow();
      } catch (e) {
        if (!stop) setOnline(!isOffline(e));
      }
    };
    void tick();
    const t = window.setInterval(() => void tick(), 20_000);
    const back = () => void tick();
    window.addEventListener('online', back);
    return () => { stop = true; window.clearInterval(t); window.removeEventListener('online', back); };
  }, [userId, sendNow]);

  const markOffline = useCallback(() => setOnline(false), []);
  const remove = useCallback((ref: string) => { if (userId) dropSale(userId, ref); }, [userId]);
  return { queue, online, sending, sendNow, markOffline, remove };
}

export type OfflineQueue = ReturnType<typeof useOfflineQueue>;
