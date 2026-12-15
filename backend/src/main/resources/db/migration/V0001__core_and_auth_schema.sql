-- Phase 1: branches, settings, audit log, users, roles, permissions, sessions,
-- manager override tokens. Every business table carries the five audit columns.

CREATE SCHEMA IF NOT EXISTS core;
CREATE SCHEMA IF NOT EXISTS auth;

-- ---------------------------------------------------------------- core
CREATE TABLE core.branches (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code        varchar(10)  NOT NULL UNIQUE,
    name        varchar(100) NOT NULL,
    address     varchar(255),
    phone       varchar(30),
    active      boolean      NOT NULL DEFAULT true,
    created_at  timestamp    NOT NULL,
    updated_at  timestamp    NOT NULL,
    created_by  varchar(60)  NOT NULL,
    updated_by  varchar(60)  NOT NULL,
    ip_address  varchar(45),
    CONSTRAINT branches_code_format CHECK (code ~ '^[A-Z0-9]{2,10}$')
);

CREATE TABLE core.settings (
    key         varchar(80) PRIMARY KEY,
    value       text        NOT NULL,
    created_at  timestamp   NOT NULL,
    updated_at  timestamp   NOT NULL,
    created_by  varchar(60) NOT NULL,
    updated_by  varchar(60) NOT NULL,
    ip_address  varchar(45)
);

CREATE TABLE core.audit_log (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    occurred_at  timestamp    NOT NULL,
    actor        varchar(60)  NOT NULL,
    action       varchar(80)  NOT NULL,
    entity_type  varchar(60)  NOT NULL,
    entity_id    varchar(60),
    branch_id    bigint,
    reason       varchar(500),
    details      text,
    ip_address   varchar(45)
);
CREATE INDEX audit_log_occurred_idx ON core.audit_log (occurred_at DESC);
CREATE INDEX audit_log_entity_idx   ON core.audit_log (entity_type, entity_id);
CREATE INDEX audit_log_actor_idx    ON core.audit_log (actor, occurred_at DESC);

-- ---------------------------------------------------------------- auth
CREATE TABLE auth.permissions (
    code         varchar(80)  PRIMARY KEY,
    module       varchar(30)  NOT NULL,
    description  varchar(200) NOT NULL,
    CONSTRAINT permissions_code_format CHECK (code ~ '^[a-z]+(\.[a-z-]+)+$')
);

CREATE TABLE auth.roles (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code        varchar(40)  NOT NULL UNIQUE,
    name        varchar(80)  NOT NULL,
    is_system   boolean      NOT NULL DEFAULT false,
    created_at  timestamp    NOT NULL,
    updated_at  timestamp    NOT NULL,
    created_by  varchar(60)  NOT NULL,
    updated_by  varchar(60)  NOT NULL,
    ip_address  varchar(45),
    CONSTRAINT roles_code_format CHECK (code ~ '^[A-Z][A-Z0-9_]{1,39}$')
);

CREATE TABLE auth.role_permissions (
    role_id          bigint      NOT NULL REFERENCES auth.roles (id) ON DELETE CASCADE,
    permission_code  varchar(80) NOT NULL REFERENCES auth.permissions (code),
    PRIMARY KEY (role_id, permission_code)
);

CREATE TABLE auth.users (
    id                    bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    username              varchar(60)  NOT NULL,
    full_name             varchar(120) NOT NULL,
    password_hash         varchar(100) NOT NULL,
    enabled               boolean      NOT NULL DEFAULT true,
    failed_attempts       int          NOT NULL DEFAULT 0,
    locked_until          timestamp,
    must_change_password  boolean      NOT NULL DEFAULT true,
    last_login_at         timestamp,
    default_branch_id     bigint REFERENCES core.branches (id),
    created_at            timestamp    NOT NULL,
    updated_at            timestamp    NOT NULL,
    created_by            varchar(60)  NOT NULL,
    updated_by            varchar(60)  NOT NULL,
    ip_address            varchar(45),
    CONSTRAINT users_username_format CHECK (username ~ '^[a-z0-9._-]{3,60}$')
);
CREATE UNIQUE INDEX users_username_uq ON auth.users (lower(username));

CREATE TABLE auth.user_roles (
    user_id  bigint NOT NULL REFERENCES auth.users (id) ON DELETE CASCADE,
    role_id  bigint NOT NULL REFERENCES auth.roles (id),
    PRIMARY KEY (user_id, role_id)
);

CREATE TABLE auth.user_branches (
    user_id    bigint NOT NULL REFERENCES auth.users (id) ON DELETE CASCADE,
    branch_id  bigint NOT NULL REFERENCES core.branches (id),
    PRIMARY KEY (user_id, branch_id)
);

CREATE TABLE auth.sessions (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id        bigint       NOT NULL REFERENCES auth.users (id) ON DELETE CASCADE,
    branch_id      bigint       NOT NULL REFERENCES core.branches (id),
    user_agent     varchar(300),
    ip_address     varchar(45),
    created_at     timestamp    NOT NULL,
    last_used_at   timestamp    NOT NULL,
    expires_at     timestamp    NOT NULL,
    revoked_at     timestamp,
    revoked_reason varchar(40)
);
CREATE INDEX sessions_user_idx ON auth.sessions (user_id) WHERE revoked_at IS NULL;

-- One row per refresh token ever issued. Only the newest per session is live;
-- presenting a rotated one means it was copied, so every session of that user
-- is revoked.
CREATE TABLE auth.refresh_tokens (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    session_id  bigint      NOT NULL REFERENCES auth.sessions (id) ON DELETE CASCADE,
    token_hash  varchar(64) NOT NULL UNIQUE,
    created_at  timestamp   NOT NULL,
    rotated_at  timestamp
);

-- Single-use manager approvals at the till (void, big discount, return).
CREATE TABLE auth.override_tokens (
    id               bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    token_hash       varchar(64)  NOT NULL UNIQUE,
    permission_code  varchar(80)  NOT NULL REFERENCES auth.permissions (code),
    action           varchar(80)  NOT NULL,
    reference        varchar(80),
    requested_by     varchar(60)  NOT NULL,
    approved_by      varchar(60)  NOT NULL,
    created_at       timestamp    NOT NULL,
    expires_at       timestamp    NOT NULL,
    used_at          timestamp
);
