import { useEffect, useRef, useState } from 'react';

/** What the customer-facing screen shows; sent by the till on every change. */
export type DisplayState = {
  cashier: string;
  customer: string | null;
  points: number | null;
  lines: { name: string; variant: string; qty: number; gross: number; net: number }[];
  gross: number;
  discount: number;
  total: number;
  pieces: number;
  done: { invoiceNo: string; total: number; change: number; earned: number; balance: number | null; customer: string | null } | null;
};

const CHANNEL = 'ug-customer-display';

/**
 * Till side: sends the bill to any customer screen open in this browser (a second
 * window on the shop PC's second monitor). A screen that opens later asks with
 * "hello" and gets the current bill straight away.
 */
export function useDisplayFeed(state: DisplayState) {
  const latest = useRef(state);
  const channel = useRef<BroadcastChannel | null>(null);
  useEffect(() => {
    if (typeof BroadcastChannel === 'undefined') return;
    const ch = new BroadcastChannel(CHANNEL);
    channel.current = ch;
    ch.onmessage = (e) => { if (e.data === 'hello') ch.postMessage(latest.current); };
    return () => { ch.close(); channel.current = null; };
  }, []);
  const json = JSON.stringify(state);
  useEffect(() => {
    latest.current = JSON.parse(json) as DisplayState;
    channel.current?.postMessage(latest.current);
  }, [json]);
}

/** Screen side: the latest bill from the till, or null until the till answers. */
export function useDisplayState(): DisplayState | null {
  const [state, setState] = useState<DisplayState | null>(null);
  useEffect(() => {
    if (typeof BroadcastChannel === 'undefined') return;
    const ch = new BroadcastChannel(CHANNEL);
    ch.onmessage = (e) => { if (e.data && typeof e.data === 'object') setState(e.data as DisplayState); };
    ch.postMessage('hello');
    return () => ch.close();
  }, []);
  return state;
}

/** Opens the customer screen in its own window, to drag onto the customer-facing monitor. */
export function openCustomerScreen() {
  window.open('/pos/display', CHANNEL, 'popup=yes,width=1280,height=800');
}
