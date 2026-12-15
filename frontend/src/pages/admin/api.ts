export type RoleRef = { id: number; code: string; name: string };

export type UserRow = {
  id: number;
  username: string;
  fullName: string;
  enabled: boolean;
  locked: boolean;
  mustChangePassword: boolean;
  lastLoginAt: string | null;
  roles: RoleRef[];
  branchIds: number[];
  defaultBranchId: number | null;
  createdAt: string;
  createdBy: string;
};

export type Page<T> = { items: T[]; page: number; size: number; total: number };

export type Role = {
  id: number;
  code: string;
  name: string;
  system: boolean;
  editable: boolean;
  userCount: number;
  permissions: string[];
};

export type Permission = { code: string; module: string; description: string };

export type Branch = { id: number; code: string; name: string; address: string | null; phone: string | null; active: boolean };

export type AuditRow = {
  id: number;
  occurredAt: string;
  actor: string;
  action: string;
  entityType: string;
  entityId: string | null;
  branchId: number | null;
  reason: string | null;
  details: string | null;
  ipAddress: string | null;
};

export type SessionRow = {
  id: number;
  branchId: number;
  userAgent: string | null;
  ipAddress: string | null;
  createdAt: string;
  lastUsedAt: string;
};

export const MODULE_LABELS: Record<string, string> = {
  auth: 'Users & roles',
  audit: 'Activity log',
  settings: 'Settings',
  branches: 'Branches',
  catalog: 'Products',
  party: 'Customers & suppliers',
  inventory: 'Stock',
  sales: 'Sales',
  accounting: 'Accounts',
  reports: 'Reports',
  online: 'Online store',
};
