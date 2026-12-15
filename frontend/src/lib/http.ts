import { ApiError, toApiError } from './api-error';
import type { AuthResponse } from '@/auth/types';

/**
 * The access token lives only in memory. The refresh token is an httpOnly
 * cookie the browser sends to /api/auth/refresh; on a page load the app asks
 * for a new access token with it.
 */
let accessToken: string | null = null;
let onSessionEnded: (() => void) | null = null;
let onTokens: ((r: AuthResponse) => void) | null = null;

export function setAccessToken(token: string | null) {
  accessToken = token;
}

export function onAuthEvents(handlers: { ended: () => void; tokens: (r: AuthResponse) => void }) {
  onSessionEnded = handlers.ended;
  onTokens = handlers.tokens;
}

type Method = 'GET' | 'POST' | 'PUT' | 'DELETE';
type Opts = { method?: Method; body?: unknown; auth?: boolean; retry?: boolean };

async function raw(path: string, opts: Opts): Promise<Response> {
  const headers: Record<string, string> = { Accept: 'application/json' };
  const isForm = opts.body instanceof FormData;
  if (opts.body !== undefined && !isForm) headers['Content-Type'] = 'application/json';
  if (opts.auth !== false && accessToken) headers.Authorization = `Bearer ${accessToken}`;
  return fetch(`/api${path}`, {
    method: opts.method ?? 'GET',
    headers,
    body: opts.body === undefined ? undefined : isForm ? (opts.body as FormData) : JSON.stringify(opts.body),
    credentials: 'same-origin',
  });
}

let refreshing: Promise<AuthResponse | null> | null = null;

/**
 * One refresh at a time, across tabs too (Web Locks): refresh tokens rotate, and
 * two tabs sending the same old token would look like theft and sign everyone out.
 */
export function refreshSession(): Promise<AuthResponse | null> {
  if (refreshing) return refreshing;
  const run = async (): Promise<AuthResponse | null> => {
    const res = await raw('/auth/refresh', { method: 'POST', auth: false });
    if (!res.ok) {
      accessToken = null;
      return null;
    }
    const body = (await res.json()) as AuthResponse;
    accessToken = body.accessToken;
    onTokens?.(body);
    return body;
  };
  const locked: Promise<AuthResponse | null> =
    typeof navigator !== 'undefined' && navigator.locks
      ? (navigator.locks.request('pos.auth.refresh', run) as unknown as Promise<AuthResponse | null>)
      : run();
  const current = locked.finally(() => {
    refreshing = null;
  });
  refreshing = current;
  return current;
}

export async function request<T>(path: string, opts: Opts = {}): Promise<T> {
  let res = await raw(path, opts);
  if (res.status === 401 && opts.auth !== false && opts.retry !== false) {
    const renewed = await refreshSession();
    if (!renewed) {
      onSessionEnded?.();
      throw await toApiError(res);
    }
    res = await raw(path, opts);
  }
  if (!res.ok) throw await toApiError(res);
  if (res.status === 204) return undefined as T;
  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

/** Downloads a file (e.g. an Excel template) with the user's token and saves it. */
export async function download(path: string, filename: string): Promise<void> {
  let res = await raw(path, {});
  if (res.status === 401 && (await refreshSession())) res = await raw(path, {});
  if (!res.ok) throw await toApiError(res);
  const url = URL.createObjectURL(await res.blob());
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.click();
  URL.revokeObjectURL(url);
}

export const http = {
  get: <T>(path: string) => request<T>(path),
  upload: <T>(path: string, form: FormData) => request<T>(path, { method: 'POST', body: form }),
  post: <T>(path: string, body?: unknown, opts: Omit<Opts, 'method' | 'body'> = {}) =>
    request<T>(path, { ...opts, method: 'POST', body: body ?? {} }),
  put: <T>(path: string, body: unknown) => request<T>(path, { method: 'PUT', body }),
  del: <T>(path: string) => request<T>(path, { method: 'DELETE' }),
};

export { ApiError };
