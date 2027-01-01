import {
  createRootRouteWithContext,
  createRoute,
  createRouter,
  Outlet,
  redirect,
} from '@tanstack/react-router';
import type { ReactNode } from 'react';
import type { AuthState } from './auth/types';
import { buildAbility, canDo } from './auth/ability';
import { AppLayout } from './layout/AppLayout';
import { LoginPage } from './pages/LoginPage';
import { ChangePasswordPage } from './pages/ChangePasswordPage';
import { DashboardPage } from './pages/DashboardPage';
import { AccountPage } from './pages/AccountPage';
import { NotFoundPage } from './pages/NotFoundPage';
import { UsersPage } from './pages/admin/UsersPage';
import { RolesPage } from './pages/admin/RolesPage';
import { BranchesPage } from './pages/admin/BranchesPage';
import { SettingsPage } from './pages/admin/SettingsPage';
import { AuditPage } from './pages/admin/AuditPage';
import { ProductsPage } from './pages/catalog/ProductsPage';
import { LabelsPage } from './pages/catalog/LabelsPage';
import { ImportPage } from './pages/catalog/ImportPage';
import { CategoriesPage } from './pages/catalog/CategoriesPage';
import { CustomersPage } from './pages/people/CustomersPage';
import { SuppliersPage } from './pages/people/SuppliersPage';
import { SalesmenPage } from './pages/people/SalesmenPage';
import { ChartOfAccountsPage } from './pages/accounts/ChartOfAccountsPage';
import { JournalPage } from './pages/accounts/JournalPage';
import { VoucherPage } from './pages/accounts/VoucherPage';
import { LedgerPage } from './pages/accounts/LedgerPage';
import { TrialBalancePage } from './pages/accounts/TrialBalancePage';
import { PeriodsPage } from './pages/accounts/PeriodsPage';
import { PaymentMethodsPage } from './pages/accounts/PaymentMethodsPage';
import { StockPage } from './pages/inventory/StockPage';
import { DocumentsPage } from './pages/inventory/DocumentsPage';
import { StockDocFormPage } from './pages/inventory/StockDocFormPage';
import { CountsPage } from './pages/inventory/CountsPage';
import { SupplierBalancesPage } from './pages/inventory/SupplierBalancesPage';
import { TillPage } from './pages/sales/TillPage';
import { InvoicesPage } from './pages/sales/InvoicesPage';
import { ShiftsPage } from './pages/sales/ShiftsPage';
import { SalesReportPage } from './pages/reports/SalesReportPage';
import { CustomerDisplay } from './pages/sales/CustomerDisplay';
import { StatementPage } from './pages/reports/StatementPage';
import { StockReportPage } from './pages/reports/StockReportPage';
import { CustomersOwingPage } from './pages/reports/CustomersOwingPage';
import { OpeningBalancesPage } from './pages/setup/OpeningBalancesPage';
import { YearEndPage } from './pages/setup/YearEndPage';
import { GoLivePage } from './pages/setup/GoLivePage';
import { OnlineOrdersPage } from './pages/online/OnlineOrdersPage';
import { ShopifySyncPage } from './pages/online/ShopifySyncPage';
import { SettlementsPage } from './pages/online/SettlementsPage';
import { TransfersPage } from './pages/inventory/TransfersPage';

export type RouterContext = { auth: AuthState };

const rootRoute = createRootRouteWithContext<RouterContext>()({
  component: Outlet,
  notFoundComponent: NotFoundPage,
});

const loginRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/login',
  validateSearch: (s: Record<string, unknown>): { redirect?: string } => ({
    redirect: typeof s.redirect === 'string' ? s.redirect : undefined,
  }),
  beforeLoad: ({ context }) => {
    if (context.auth.status === 'authed') throw redirect({ to: '/' });
    if (context.auth.status === 'must-change-password') throw redirect({ to: '/change-password' });
  },
  component: LoginPage,
});

const changePasswordRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/change-password',
  beforeLoad: ({ context }) => {
    if (context.auth.status === 'guest') throw redirect({ to: '/login', search: {} });
  },
  component: ChangePasswordPage,
});

const appRoute = createRoute({
  getParentRoute: () => rootRoute,
  id: 'app',
  beforeLoad: ({ context, location }) => {
    if (context.auth.status === 'guest') {
      throw redirect({ to: '/login', search: { redirect: location.href } });
    }
    if (context.auth.status === 'must-change-password') throw redirect({ to: '/change-password' });
  },
  component: AppLayout,
});

/** Direct-URL guard: bounce to the dashboard when the permission is missing. */
const need = (permission: string) => ({ context }: { context: RouterContext }) => {
  if (context.auth.status === 'loading') return;
  if (!canDo(buildAbility(context.auth.user), permission)) throw redirect({ to: '/' });
};

const dashboardRoute = createRoute({ getParentRoute: () => appRoute, path: '/', component: DashboardPage });
const accountRoute = createRoute({ getParentRoute: () => appRoute, path: '/account', component: AccountPage });
const usersRoute = createRoute({
  getParentRoute: () => appRoute, path: '/admin/users', beforeLoad: need('auth.users.read'), component: UsersPage,
});
const rolesRoute = createRoute({
  getParentRoute: () => appRoute, path: '/admin/roles', beforeLoad: need('auth.roles.read'), component: RolesPage,
});
const branchesRoute = createRoute({
  getParentRoute: () => appRoute, path: '/admin/branches', beforeLoad: need('branches.manage'),
  component: BranchesPage,
});
const settingsRoute = createRoute({
  getParentRoute: () => appRoute, path: '/admin/settings', beforeLoad: need('settings.write'),
  component: SettingsPage,
});
const auditRoute = createRoute({
  getParentRoute: () => appRoute, path: '/admin/audit', beforeLoad: need('audit.read'), component: AuditPage,
});

const productsRoute = createRoute({
  getParentRoute: () => appRoute, path: '/catalog/products', beforeLoad: need('catalog.products.read'), component: ProductsPage,
  validateSearch: (s: Record<string, unknown>): { open?: number } => {
    const open = Number(s.open);
    return Number.isInteger(open) && open > 0 ? { open } : {};
  },
});
const labelsRoute = createRoute({
  getParentRoute: () => appRoute, path: '/catalog/labels', beforeLoad: need('catalog.products.read'), component: LabelsPage,
});
const importRoute = createRoute({
  getParentRoute: () => appRoute, path: '/catalog/import', beforeLoad: need('catalog.import.run'), component: ImportPage,
});
const categoriesRoute = createRoute({
  getParentRoute: () => appRoute, path: '/catalog/categories', beforeLoad: need('catalog.products.write'),
  component: CategoriesPage,
});
const customersRoute = createRoute({
  getParentRoute: () => appRoute, path: '/customers', beforeLoad: need('party.customers.read'), component: CustomersPage,
});
const suppliersRoute = createRoute({
  getParentRoute: () => appRoute, path: '/suppliers', beforeLoad: need('party.suppliers.read'), component: SuppliersPage,
});
const salesmenRoute = createRoute({
  getParentRoute: () => appRoute, path: '/salesmen', beforeLoad: need('party.salesmen.read'), component: SalesmenPage,
});

const chartRoute = createRoute({
  getParentRoute: () => appRoute, path: '/accounts/chart', beforeLoad: need('accounting.accounts.read'),
  component: ChartOfAccountsPage,
});
const journalRoute = createRoute({
  getParentRoute: () => appRoute, path: '/accounts/journal', beforeLoad: need('accounting.journals.read'), component: JournalPage,
});
const voucherRoute = createRoute({
  getParentRoute: () => appRoute, path: '/accounts/voucher', beforeLoad: need('accounting.journals.write'), component: VoucherPage,
});
const ledgerRoute = createRoute({
  getParentRoute: () => appRoute, path: '/accounts/ledger', beforeLoad: need('accounting.journals.read'),
  validateSearch: (s: Record<string, unknown>): { accountId?: number } => ({
    accountId: s.accountId != null && !Number.isNaN(Number(s.accountId)) ? Number(s.accountId) : undefined,
  }),
  component: LedgerPage,
});
const trialBalanceRoute = createRoute({
  getParentRoute: () => appRoute, path: '/accounts/trial-balance', beforeLoad: need('accounting.reports.read'),
  component: TrialBalancePage,
});
const periodsRoute = createRoute({
  getParentRoute: () => appRoute, path: '/accounts/periods', beforeLoad: need('accounting.journals.read'), component: PeriodsPage,
});
const paymentMethodsRoute = createRoute({
  getParentRoute: () => appRoute, path: '/accounts/payment-methods', beforeLoad: need('accounting.accounts.read'),
  component: PaymentMethodsPage,
});

const inv = <P extends string>(path: P, permission: string, component: () => ReactNode) =>
  createRoute({ getParentRoute: () => appRoute, path, beforeLoad: need(permission), component });
const stockRoute = inv('/inventory/stock', 'inventory.stock.read', StockPage);
const purchasesRoute = inv('/inventory/purchases', 'inventory.purchases.read', () => <DocumentsPage kind="PURCHASE" />);
const newPurchaseRoute = inv('/inventory/purchases/new', 'inventory.purchases.write', () => <StockDocFormPage mode="purchase" />);
const returnsRoute = inv('/inventory/returns', 'inventory.purchases.read', () => <DocumentsPage kind="PURCHASE_RETURN" />);
const newReturnRoute = inv('/inventory/returns/new', 'inventory.purchases.write', () => <StockDocFormPage mode="return" />);
const adjustmentsRoute = inv('/inventory/adjustments', 'inventory.adjustments.write', () => <DocumentsPage kind="ADJUSTMENT" />);
const newAdjustmentRoute = inv('/inventory/adjustments/new', 'inventory.adjustments.write', () => <StockDocFormPage mode="adjustment" />);
const countsRoute = inv('/inventory/counts', 'inventory.adjustments.write', CountsPage);
const supplierPaymentsRoute = inv('/inventory/supplier-payments', 'accounting.payments.write', () => <DocumentsPage kind="SUPPLIER_PAYMENT" />);
const supplierBalancesRoute = inv('/suppliers/balances', 'party.suppliers.read', SupplierBalancesPage);

const invoicesRoute = inv('/sales/invoices', 'sales.invoices.read', InvoicesPage);
const shiftsRoute = inv('/sales/shifts', 'sales.shifts.write', ShiftsPage);

const salesReportRoute = inv('/reports/sales', 'reports.sales.read', SalesReportPage);
const pnlRoute = inv('/reports/profit-and-loss', 'accounting.reports.read', () => <StatementPage key="pnl" kind="pnl" />);
const balanceSheetRoute = inv('/reports/balance-sheet', 'accounting.reports.read', () => <StatementPage key="bs" kind="bs" />);
const stockReportRoute = inv('/reports/stock', 'reports.stock.read', StockReportPage);
const owingRoute = inv('/reports/customers-owing', 'reports.sales.read', CustomersOwingPage);

const openingRoute = inv('/setup/opening', 'accounting.opening.write', OpeningBalancesPage);
const yearEndRoute = inv('/accounts/year-end', 'accounting.reports.read', YearEndPage);
const goLiveRoute = inv('/setup/go-live', 'settings.write', GoLivePage);

const onlineOrdersRoute = inv('/online/orders', 'online.orders.read', OnlineOrdersPage);
const shopifySyncRoute = inv('/online/sync', 'online.sync.manage', ShopifySyncPage);
const transfersRoute = inv('/inventory/transfers', 'inventory.stock.read', TransfersPage);
const settlementsRoute = inv('/online/settlements', 'online.orders.read', SettlementsPage);

/** The till is full screen (no sidebar) but has the same sign-in and permission guards. */
const tillRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/pos',
  beforeLoad: ({ context, location }) => {
    if (context.auth.status === 'guest') throw redirect({ to: '/login', search: { redirect: location.href } });
    if (context.auth.status === 'must-change-password') throw redirect({ to: '/change-password' });
    need('sales.invoices.write')({ context });
  },
  component: TillPage,
});

/** The screen facing the customer: full screen, fed by the till in this browser. */
const customerDisplayRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/pos/display',
  beforeLoad: ({ context, location }) => {
    if (context.auth.status === 'guest') throw redirect({ to: '/login', search: { redirect: location.href } });
    if (context.auth.status === 'must-change-password') throw redirect({ to: '/change-password' });
    need('sales.invoices.write')({ context });
  },
  component: CustomerDisplay,
});

const routeTree = rootRoute.addChildren([
  tillRoute,
  customerDisplayRoute,
  loginRoute,
  changePasswordRoute,
  appRoute.addChildren([
    dashboardRoute, accountRoute, usersRoute, rolesRoute, branchesRoute, settingsRoute, auditRoute,
    productsRoute, labelsRoute, importRoute, categoriesRoute, customersRoute, suppliersRoute, salesmenRoute,
    salesReportRoute, pnlRoute, balanceSheetRoute, stockReportRoute, owingRoute, openingRoute, yearEndRoute, goLiveRoute, onlineOrdersRoute, shopifySyncRoute, settlementsRoute, transfersRoute,
    chartRoute, journalRoute, voucherRoute, ledgerRoute, trialBalanceRoute, periodsRoute, paymentMethodsRoute,
    stockRoute, purchasesRoute, newPurchaseRoute, returnsRoute, newReturnRoute, adjustmentsRoute, newAdjustmentRoute,
    countsRoute, supplierPaymentsRoute, supplierBalancesRoute, invoicesRoute, shiftsRoute,
  ]),
]);

export const router = createRouter({
  routeTree,
  context: { auth: { status: 'loading', user: null } },
  defaultPreload: 'intent',
});

declare module '@tanstack/react-router' {
  interface Register {
    router: typeof router;
  }
}
