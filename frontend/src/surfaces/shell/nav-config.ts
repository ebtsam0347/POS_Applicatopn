import {
  ArrowRightLeft,
  BookOpen,
  Globe,
  RefreshCw,
  CalendarRange,
  Rocket,
  WalletCards,
  BarChart3,
  ChartPie,
  HandHeart,
  PackageSearch,
  Wallet,
  Clock,
  ReceiptText,
  ShoppingCart,
  Boxes,
  Building2,
  CalendarCheck,
  ClipboardCheck,
  CreditCard,
  FilePlus2,
  FolderTree,
  HandCoins,
  Landmark,
  LayoutDashboard,
  ListTree,
  Package,
  PackageMinus,
  PackagePlus,
  Barcode,
  Receipt,
  Scale,
  ScrollText,
  Settings,
  ShieldCheck,
  SlidersHorizontal,
  Truck,
  Upload,
  UserRoundCheck,
  Users,
  UsersRound,
  type LucideIcon,
} from 'lucide-react';
import type { NavBadge } from './Sidebar/NavBadge';

/**
 * One row of the sidebar (and one entry of the command palette and the
 * breadcrumb). The sidebar hides a row the user has no permission for —
 * "permissions hide, not disable" — the same rule the routes enforce.
 */
export interface NavItem {
  key: string;
  label: string;
  icon?: LucideIcon;
  to?: string;
  children?: NavItem[];
  /** Small "NEW" / "BETA" pill next to the label. */
  badge?: NavBadge;
  /** Live count pill after the label, e.g. items running low. */
  countSuffix?: number;
  /** Permission code (`module.resource.verb`) needed to see the row. Undefined = everyone. */
  permission?: string;
}

export interface NavGroup {
  key: string;
  label: string;
  items: NavItem[];
}

export const navGroups: NavGroup[] = [
  {
    key: 'work',
    label: 'Work',
    items: [{ key: 'dashboard', label: 'Dashboard', icon: LayoutDashboard, to: '/' }],
  },
  {
    key: 'sales',
    label: 'Sales',
    items: [
      { key: 'till', label: 'Till', icon: ShoppingCart, to: '/pos', permission: 'sales.invoices.write' },
      { key: 'bills', label: 'Bills', icon: ReceiptText, to: '/sales/invoices', permission: 'sales.invoices.read' },
      { key: 'shifts', label: 'Shifts', icon: Clock, to: '/sales/shifts', permission: 'sales.shifts.write' },
    ],
  },
  {
    key: 'online',
    label: 'Online store',
    items: [
      { key: 'online-orders', label: 'Online orders', icon: Globe, to: '/online/orders', permission: 'online.orders.read' },
      { key: 'settlements', label: 'COD and payouts', icon: HandCoins, to: '/online/settlements', permission: 'online.orders.read' },
      { key: 'shopify-sync', label: 'Shopify sync', icon: RefreshCw, to: '/online/sync', permission: 'online.sync.manage' },
    ],
  },
  {
    key: 'products',
    label: 'Products',
    items: [
      { key: 'products', label: 'Products', icon: Package, to: '/catalog/products', permission: 'catalog.products.read' },
      { key: 'labels', label: 'Barcode labels', icon: Barcode, to: '/catalog/labels', permission: 'catalog.products.read' },
      { key: 'import', label: 'Import products', icon: Upload, to: '/catalog/import', permission: 'catalog.import.run' },
      { key: 'categories', label: 'Categories', icon: FolderTree, to: '/catalog/categories', permission: 'catalog.products.write' },
    ],
  },
  {
    key: 'stock',
    label: 'Stock',
    items: [
      { key: 'stock', label: 'Stock', icon: Boxes, to: '/inventory/stock', permission: 'inventory.stock.read' },
      { key: 'purchases', label: 'Purchases', icon: PackagePlus, to: '/inventory/purchases', permission: 'inventory.purchases.read' },
      { key: 'returns', label: 'Returns to suppliers', icon: PackageMinus, to: '/inventory/returns', permission: 'inventory.purchases.read' },
      { key: 'adjustments', label: 'Adjustments', icon: SlidersHorizontal, to: '/inventory/adjustments', permission: 'inventory.adjustments.write' },
      { key: 'transfers', label: 'Transfers', icon: ArrowRightLeft, to: '/inventory/transfers', permission: 'inventory.stock.read' },
      { key: 'counts', label: 'Stock counts', icon: ClipboardCheck, to: '/inventory/counts', permission: 'inventory.adjustments.write' },
      { key: 'supplier-payments', label: 'Supplier payments', icon: HandCoins, to: '/inventory/supplier-payments', permission: 'accounting.payments.write' },
      { key: 'supplier-balances', label: 'What we owe', icon: Receipt, to: '/suppliers/balances', permission: 'party.suppliers.read' },
    ],
  },
  {
    key: 'people',
    label: 'People',
    items: [
      { key: 'customers', label: 'Customers', icon: UsersRound, to: '/customers', permission: 'party.customers.read' },
      { key: 'suppliers', label: 'Suppliers', icon: Truck, to: '/suppliers', permission: 'party.suppliers.read' },
      { key: 'salesmen', label: 'Salesmen', icon: UserRoundCheck, to: '/salesmen', permission: 'party.salesmen.read' },
    ],
  },
  {
    key: 'reports',
    label: 'Reports',
    items: [
      { key: 'report-sales', label: 'Sales report', icon: BarChart3, to: '/reports/sales', permission: 'reports.sales.read' },
      { key: 'report-pnl', label: 'Profit & loss', icon: ChartPie, to: '/reports/profit-and-loss', permission: 'accounting.reports.read' },
      { key: 'report-bs', label: 'Balance sheet', icon: Wallet, to: '/reports/balance-sheet', permission: 'accounting.reports.read' },
      { key: 'report-stock', label: 'Stock report', icon: PackageSearch, to: '/reports/stock', permission: 'reports.stock.read' },
      { key: 'report-owing', label: 'Customers who owe', icon: HandHeart, to: '/reports/customers-owing', permission: 'reports.sales.read' },
    ],
  },
  {
    key: 'accounts',
    label: 'Accounts',
    items: [
      { key: 'journal', label: 'Journal', icon: BookOpen, to: '/accounts/journal', permission: 'accounting.journals.read' },
      { key: 'voucher', label: 'New voucher', icon: FilePlus2, to: '/accounts/voucher', permission: 'accounting.journals.write' },
      { key: 'ledger', label: 'Ledger', icon: Landmark, to: '/accounts/ledger', permission: 'accounting.journals.read' },
      { key: 'trial-balance', label: 'Trial balance', icon: Scale, to: '/accounts/trial-balance', permission: 'accounting.reports.read' },
      { key: 'chart', label: 'Chart of accounts', icon: ListTree, to: '/accounts/chart', permission: 'accounting.accounts.read' },
      { key: 'payment-methods', label: 'Payment methods', icon: CreditCard, to: '/accounts/payment-methods', permission: 'accounting.accounts.read' },
      { key: 'periods', label: 'Months', icon: CalendarCheck, to: '/accounts/periods', permission: 'accounting.journals.read' },
      { key: 'year-end', label: 'Year-end close', icon: CalendarRange, to: '/accounts/year-end', permission: 'accounting.reports.read' },
      { key: 'opening', label: 'Opening balances', icon: WalletCards, to: '/setup/opening', permission: 'accounting.opening.write' },
    ],
  },
  {
    key: 'admin',
    label: 'Admin',
    items: [
      { key: 'users', label: 'Users', icon: Users, to: '/admin/users', permission: 'auth.users.read' },
      { key: 'roles', label: 'Roles & permissions', icon: ShieldCheck, to: '/admin/roles', permission: 'auth.roles.read' },
      { key: 'branches', label: 'Branches', icon: Building2, to: '/admin/branches', permission: 'branches.manage' },
      { key: 'go-live', label: 'Go-live checklist', icon: Rocket, to: '/setup/go-live', permission: 'settings.write' },
      { key: 'settings', label: 'Shop settings', icon: Settings, to: '/admin/settings', permission: 'settings.write' },
      { key: 'audit', label: 'Activity log', icon: ScrollText, to: '/admin/audit', permission: 'audit.read' },
    ],
  },
];
