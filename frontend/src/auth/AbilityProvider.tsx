import { useMemo, type ReactNode } from 'react';
import { AbilityContext, buildAbility } from './ability';
import { useAuth } from './AuthProvider';

export function AbilityProvider({ children }: { children: ReactNode }) {
  const { user } = useAuth();
  const ability = useMemo(() => buildAbility(user), [user]);
  return <AbilityContext value={ability}>{children}</AbilityContext>;
}
