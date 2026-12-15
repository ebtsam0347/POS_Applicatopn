-- Permission catalog for every module in the plan, seeded now so roles are
-- complete from day one. PermissionCatalogTest fails the build if a controller
-- uses a code that is not listed here.

INSERT INTO auth.permissions (code, module, description) VALUES
 ('auth.users.read',            'auth',       'See users'),
 ('auth.users.write',           'auth',       'Create, edit, disable users and reset passwords'),
 ('auth.roles.read',            'auth',       'See roles and their permissions'),
 ('auth.roles.write',           'auth',       'Create and edit roles'),
 ('auth.roles.assign',          'auth',       'Give roles to users'),
 ('auth.sessions.manage',       'auth',       'See and sign out other users'' devices'),
 ('audit.read',                 'audit',      'See the activity log and login history'),
 ('settings.write',             'settings',   'Change shop settings'),
 ('branches.manage',            'branches',   'Create and edit branches'),
 ('branches.all',               'branches',   'Work in and see every branch'),
 ('catalog.products.read',      'catalog',    'See products'),
 ('catalog.products.write',     'catalog',    'Create and edit products'),
 ('catalog.prices.write',       'catalog',    'Change prices'),
 ('party.customers.read',       'party',      'See customers'),
 ('party.customers.write',      'party',      'Create and edit customers'),
 ('party.suppliers.read',       'party',      'See suppliers'),
 ('party.suppliers.write',      'party',      'Create and edit suppliers'),
 ('inventory.stock.read',       'inventory',  'See stock'),
 ('inventory.purchases.read',   'inventory',  'See purchases'),
 ('inventory.purchases.write',  'inventory',  'Record purchases (GRN) and purchase returns'),
 ('inventory.adjustments.write','inventory',  'Adjust stock and write off damaged goods'),
 ('inventory.counts.approve',   'inventory',  'Approve stock counts'),
 ('inventory.transfers.write',  'inventory',  'Send and receive stock between branches'),
 ('sales.shifts.write',         'sales',      'Open and close own shift'),
 ('sales.shifts.view-all',      'sales',      'See every till''s shift'),
 ('sales.invoices.read',        'sales',      'See bills'),
 ('sales.invoices.write',       'sales',      'Sell'),
 ('sales.invoices.void',        'sales',      'Void a bill'),
 ('sales.returns.write',        'sales',      'Returns and exchanges'),
 ('sales.discounts.override',   'sales',      'Give discounts above the cashier limit'),
 ('accounting.accounts.read',   'accounting', 'See the chart of accounts'),
 ('accounting.accounts.write',  'accounting', 'Edit the chart of accounts'),
 ('accounting.journals.read',   'accounting', 'See journal entries and ledgers'),
 ('accounting.journals.write',  'accounting', 'Post journal vouchers'),
 ('accounting.receipts.write',  'accounting', 'Record customer receipts'),
 ('accounting.payments.write',  'accounting', 'Record supplier payments and expenses'),
 ('accounting.periods.close',   'accounting', 'Close periods and the year'),
 ('accounting.reports.read',    'accounting', 'See financial reports'),
 ('reports.sales.read',         'reports',    'See sales reports'),
 ('reports.stock.read',         'reports',    'See stock reports'),
 ('online.orders.read',         'online',     'See online orders'),
 ('online.orders.write',        'online',     'Pack, fulfil and cancel online orders'),
 ('online.sync.manage',         'online',     'Run and configure the Shopify sync');

INSERT INTO auth.roles (code, name, is_system, created_at, updated_at, created_by, updated_by) VALUES
 ('ADMIN',        'Admin',        true, now(), now(), 'system', 'system'),
 ('MANAGER',      'Manager',      true, now(), now(), 'system', 'system'),
 ('CASHIER',      'Cashier',      true, now(), now(), 'system', 'system'),
 ('STOCK_KEEPER', 'Stock keeper', true, now(), now(), 'system', 'system'),
 ('ACCOUNTANT',   'Accountant',   true, now(), now(), 'system', 'system');

-- ADMIN holds every permission implicitly (checked in code), so it has no rows.

INSERT INTO auth.role_permissions (role_id, permission_code)
SELECT r.id, p.code FROM auth.roles r JOIN auth.permissions p ON p.code IN (
 'auth.users.read', 'audit.read', 'branches.all',
 'catalog.products.read', 'catalog.products.write', 'catalog.prices.write',
 'party.customers.read', 'party.customers.write', 'party.suppliers.read', 'party.suppliers.write',
 'inventory.stock.read', 'inventory.purchases.read', 'inventory.purchases.write',
 'inventory.adjustments.write', 'inventory.counts.approve', 'inventory.transfers.write',
 'sales.shifts.write', 'sales.shifts.view-all', 'sales.invoices.read', 'sales.invoices.write',
 'sales.invoices.void', 'sales.returns.write', 'sales.discounts.override',
 'accounting.reports.read', 'reports.sales.read', 'reports.stock.read',
 'online.orders.read', 'online.orders.write')
WHERE r.code = 'MANAGER';

INSERT INTO auth.role_permissions (role_id, permission_code)
SELECT r.id, p.code FROM auth.roles r JOIN auth.permissions p ON p.code IN (
 'sales.shifts.write', 'sales.invoices.read', 'sales.invoices.write',
 'catalog.products.read', 'party.customers.read', 'party.customers.write', 'inventory.stock.read')
WHERE r.code = 'CASHIER';

INSERT INTO auth.role_permissions (role_id, permission_code)
SELECT r.id, p.code FROM auth.roles r JOIN auth.permissions p ON p.code IN (
 'catalog.products.read', 'catalog.products.write',
 'party.suppliers.read', 'party.suppliers.write',
 'inventory.stock.read', 'inventory.purchases.read', 'inventory.purchases.write',
 'inventory.adjustments.write', 'inventory.transfers.write', 'reports.stock.read')
WHERE r.code = 'STOCK_KEEPER';

INSERT INTO auth.role_permissions (role_id, permission_code)
SELECT r.id, p.code FROM auth.roles r JOIN auth.permissions p ON p.code IN (
 'accounting.accounts.read', 'accounting.accounts.write', 'accounting.journals.read',
 'accounting.journals.write', 'accounting.receipts.write', 'accounting.payments.write',
 'accounting.periods.close', 'accounting.reports.read',
 'party.customers.read', 'party.suppliers.read', 'sales.invoices.read',
 'inventory.purchases.read', 'reports.sales.read', 'reports.stock.read',
 'audit.read', 'branches.all')
WHERE r.code = 'ACCOUNTANT';

INSERT INTO core.branches (code, name, active, created_at, updated_at, created_by, updated_by)
VALUES ('MAIN', 'Main Branch', true, now(), now(), 'system', 'system');

INSERT INTO core.settings (key, value, created_at, updated_at, created_by, updated_by) VALUES
 ('shop.name',                         'Urban Grid', now(), now(), 'system', 'system'),
 ('shop.phone',                        '',           now(), now(), 'system', 'system'),
 ('shop.address',                      '',           now(), now(), 'system', 'system'),
 ('receipt.footer',                    'Thank you for shopping with us. Exchange within 7 days with receipt.', now(), now(), 'system', 'system'),
 ('sales.cashier-max-discount-percent','10',         now(), now(), 'system', 'system'),
 ('inventory.allow-negative-stock',    'false',      now(), now(), 'system', 'system'),
 ('security.auto-lock-minutes',        '10',         now(), now(), 'system', 'system');
