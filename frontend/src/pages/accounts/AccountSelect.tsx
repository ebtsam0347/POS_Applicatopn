import type { CSSProperties } from 'react';
import { Select } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { http } from '@/lib/http';
import type { Account } from './api';

export function useAccounts() {
  return useQuery({ queryKey: ['accounts'], queryFn: () => http.get<Account[]>('/accounting/accounts') });
}

/** Postable, active accounts, searchable by code or name. */
export function AccountSelect(props: { value?: number; onChange?: (v: number) => void; style?: CSSProperties; placeholder?: string }) {
  const accounts = useAccounts();
  return (
    <Select
      showSearch
      value={props.value}
      onChange={props.onChange}
      style={props.style ?? { width: '100%' }}
      placeholder={props.placeholder ?? 'Account'}
      loading={accounts.isLoading}
      optionFilterProp="label"
      options={(accounts.data ?? []).filter((a) => a.postable && a.active)
        .map((a) => ({ value: a.id, label: `${a.code} · ${a.name}` }))}
    />
  );
}
