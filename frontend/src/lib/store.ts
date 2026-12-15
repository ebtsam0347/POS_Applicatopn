import { useSyncExternalStore } from 'react';

/**
 * A tiny global store with the same call shape as zustand's `create`:
 *
 *   const useThing = create<Thing>((set, get) => ({ ... }));
 *   const open = useThing((s) => s.open);
 *
 * Enough for UI state that several components share (palette open, folded
 * sidebar sections). Server data stays in TanStack Query.
 */
type SetState<T> = (partial: Partial<T> | T | ((s: T) => Partial<T> | T)) => void;

export function create<T extends object>(init: (set: SetState<T>, get: () => T) => T) {
  let state: T;
  const listeners = new Set<() => void>();
  const get = () => state;
  const set: SetState<T> = (partial) => {
    const next = typeof partial === 'function' ? (partial as (s: T) => Partial<T> | T)(state) : partial;
    if (next === state) return;
    state = { ...state, ...next };
    listeners.forEach((l) => l());
  };
  state = init(set, get);
  const subscribe = (l: () => void) => {
    listeners.add(l);
    return () => listeners.delete(l);
  };
  function useStore<U>(selector: (s: T) => U): U {
    return useSyncExternalStore(subscribe, () => selector(state), () => selector(state));
  }
  useStore.getState = get;
  useStore.setState = set;
  return useStore;
}
