import { AbilityBuilder, createMongoAbility, type MongoAbility } from '@casl/ability';
import { createContextualCan } from '@casl/react';
import { createContext, useContext } from 'react';
import type { Me } from './types';

export type AppAbility = MongoAbility<[string, string]>;

/**
 * Same rules as the backend: ADMIN can do everything; "x.y.write" also gives
 * "read" on x.y; "<module>.admin" gives everything in that module. A permission
 * "sales.invoices.void" becomes can('void', 'sales.invoices').
 */
// CASL treats the action "manage" as "every action", so permission codes ending
// in ".manage" (branches.manage, auth.sessions.manage) get a plain name instead.
const verbOf = (v: string) => (v === 'manage' ? 'administer' : v);

export function buildAbility(user: Me | null): AppAbility {
  const { can, build } = new AbilityBuilder<AppAbility>(createMongoAbility);
  if (!user) return build();
  if (user.roles.includes('ADMIN')) {
    can('manage', 'all');
    return build();
  }
  for (const perm of user.permissions) {
    const dot = perm.lastIndexOf('.');
    if (dot < 0) continue;
    const subject = perm.slice(0, dot);
    const verb = verbOf(perm.slice(dot + 1));
    if (verb === 'admin') {
      can('manage', subject);
    } else if (verb === 'write') {
      can('write', subject);
      can('read', subject);
    } else {
      can(verb, subject);
    }
  }
  return build();
}

/** "auth.users.write" → ability.can('write', 'auth.users'). */
export function canDo(ability: AppAbility, permission: string): boolean {
  const dot = permission.lastIndexOf('.');
  return ability.can(verbOf(permission.slice(dot + 1)), permission.slice(0, dot));
}

export const AbilityContext = createContext<AppAbility>(buildAbility(null));
export const Can = createContextualCan(AbilityContext.Consumer);

export function useAbility(): AppAbility {
  return useContext(AbilityContext);
}

export function useCan(permission: string): boolean {
  return canDo(useAbility(), permission);
}
