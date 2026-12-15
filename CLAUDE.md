# CLAUDE.md — Urban Grid POS

POS + double-entry accounts for one garments business (shop tills, Shopify store,
more branches later). Built on the FSHRMS stack and rules, simplified to one app.
Small team, one shop PC: clarity beats cleverness.

## How to help

1. Recommend one answer; ask one question only when it truly blocks.
2. Default to the simpler thing: a Postgres column and a scheduled job.
3. No features, tables or libraries nobody asked for; mention them in one line instead.
4. Don't reopen the decisions below.

## Decisions (settled)

- Java 25, Spring Boot 4, PostgreSQL 17 + Flyway (migrations are immutable), React 19 + Vite +
  TanStack Router/Query + Ant Design 6 + CASL. One Spring Boot app; one schema per module.
- Package layout per module: `controller/ dto/request dto/response entity/ repository/ service/ config/`.
  DTOs are records with a static `of(...)`. One class per file.
- `bigint` identity keys; foreign keys are plain `Long` (only `User.roles` and `Role.permissions` are `@ManyToMany`).
- Audit columns on business tables via `AuditableEntity`; important actions go to `core.audit_log` via `AuditService`.
- Money: `numeric(15,2)`, `BigDecimal`, no unit suffix; bills in whole rupees via `Money.whole`.
- Time zone Asia/Karachi everywhere; plain `timestamp`, `LocalDateTime.now()`.
- Every controller method has `@RequirePermission`; codes must exist in the V0002 seed (`PermissionCatalogTest`).
- Errors: throw `ApiException`; clients get problem JSON with `code` and `violations`.
- Auth: RS256 JWT (15 min) + rotating refresh token in an httpOnly cookie (path /api/auth);
  reuse of a rotated token revokes every session of that user.
- Every place-bound table carries `branch_id` from the start.
- Accounting (phase 3+): balanced journal enforced in `JournalService.post()` and in the database;
  posted entries are never edited, only reversed.
- Frontend: server state in TanStack Query, URL state in search params, colours only from the theme (see design system below).

## Out of scope unless asked

Microservices, Kafka, Redis, email/SMS/push, native mobile app, custom report builder,
workflow engine, multi-company.

## Frontend design system (same family as FSHRMS)

- Look and structure come from FSHRMS `frontend-main`: dark sidebar with uppercase sections, glass
  topbar (breadcrumb, Ctrl+K palette, "+" create menu, theme switcher, user menu), footer, warm surfaces.
- Themes: `src/theme/themes/*.ts` (AntD tokens) + `src/styles/themes.css` (app CSS vars, `[data-theme]`).
  Default `vellum`; also klein, linen, tokyo-night, graphite. Keep both files in sync when adding a token.
- No hex colours in pages/components: use `theme.useToken()` or `var(--app-*)`. Hex only inside theme files.
- Shell lives in `src/surfaces/` (AppShell, shell/Sidebar, shell/Topbar, CommandPalette). Nav rows are
  defined once in `surfaces/shell/nav-config.ts` with a `permission` code; sidebar, palette and
  breadcrumb all read it. Permissions hide rows, never disable them.
- Foundation components in `src/components/`: PageHeader (eyebrow/title/description/actions), StatCard,
  KpiGrid, Section, StatusPill, EmptyState, MoneyCell, DrawerForm, FilterBar, RequestState, KbdHint.
  Use these instead of ad-hoc Cards.
- Shared UI state uses the tiny `create` store in `src/lib/store.ts` (zustand-shaped, no extra dependency).
- FSHRMS charts (recharts) are parked in `E:\POS\_to_delete\fshrms-copied-unused\components\charts`;
  bring them back with `recharts` in package.json when the Reports phase starts.
