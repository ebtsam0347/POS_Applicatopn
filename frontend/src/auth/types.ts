export type BranchRef = { id: number; code: string; name: string };

export type Me = {
  id: number;
  username: string;
  fullName: string;
  roles: string[];
  permissions: string[];
  branch: BranchRef | null;
  branches: BranchRef[];
  mustChangePassword: boolean;
};

export type AuthResponse = { accessToken: string; expiresAt: string; user: Me };

export type AuthState =
  | { status: 'loading'; user: null }
  | { status: 'guest'; user: null }
  | { status: 'must-change-password'; user: Me }
  | { status: 'authed'; user: Me };
