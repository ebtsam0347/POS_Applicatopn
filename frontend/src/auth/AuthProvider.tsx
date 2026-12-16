import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import { http, onAuthEvents, refreshSession, setAccessToken } from '@/lib/http';
import { queryClient } from '@/lib/query';
import type { AuthResponse, AuthState, Me } from './types';

type AuthContextValue = AuthState & {
  login: (username: string, password: string, branchId?: number) => Promise<Me>;
  logout: () => Promise<void>;
  /** Work in another of the user's branches; every screen reloads its data. */
  switchBranch: (branchId: number) => Promise<void>;
  changePassword: (currentPassword: string, newPassword: string) => Promise<void>;
};

const AuthContext = createContext<AuthContextValue | null>(null);

function stateFor(user: Me): AuthState {
  return user.mustChangePassword ? { status: 'must-change-password', user } : { status: 'authed', user };
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthState>({ status: 'loading', user: null });

  useEffect(() => {
    onAuthEvents({
      ended: () => {
        setAccessToken(null);
        queryClient.clear();
        setState({ status: 'guest', user: null });
      },
      tokens: (r: AuthResponse) => setState(stateFor(r.user)),
    });
    // A page load restores the session from the refresh cookie, if there is one.
    void refreshSession().then((r) => {
      if (!r) setState({ status: 'guest', user: null });
    });
  }, []);

  const apply = (r: AuthResponse) => {
    setAccessToken(r.accessToken);
    setState(stateFor(r.user));
  };

  const value: AuthContextValue = {
    ...state,
    login: async (username, password, branchId) => {
      const r = await http.post<AuthResponse>('/auth/login', { username, password, branchId }, { auth: false });
      queryClient.clear();
      apply(r);
      return r.user;
    },
    logout: async () => {
      try {
        await http.post('/auth/logout', {}, { auth: false });
      } finally {
        setAccessToken(null);
        queryClient.clear();
        setState({ status: 'guest', user: null });
      }
    },
    switchBranch: async (branchId) => {
      const r = await http.post<AuthResponse>('/auth/branch', { branchId });
      queryClient.clear();
      apply(r);
    },
    changePassword: async (currentPassword, newPassword) => {
      apply(await http.post<AuthResponse>('/auth/me/password', { currentPassword, newPassword }));
    },
  };

  return <AuthContext value={value}>{children}</AuthContext>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside <AuthProvider>');
  return ctx;
}
