// "+" button with the everyday create-actions. Each one only shows when the
// user's role allows it.

import { Dropdown, type MenuProps } from 'antd';
import { useNavigate } from '@tanstack/react-router';
import { FilePlus2, HandCoins, Package, PackagePlus, Plus, ShoppingCart, SlidersHorizontal, type LucideIcon } from 'lucide-react';
import { canDo, useAbility } from '@/auth';
import { TopbarIconButton } from './IconButton';

type Action = { key: string; label: string; icon: LucideIcon; to: string; permission: string };

export const CREATE_ACTIONS: Action[] = [
  { key: 'sale', label: 'New sale', icon: ShoppingCart, to: '/pos', permission: 'sales.invoices.write' },
  { key: 'receive', label: 'Receive goods', icon: PackagePlus, to: '/inventory/purchases/new', permission: 'inventory.purchases.write' },
  { key: 'product', label: 'Add product', icon: Package, to: '/catalog/products', permission: 'catalog.products.write' },
  { key: 'adjust', label: 'Stock adjustment', icon: SlidersHorizontal, to: '/inventory/adjustments/new', permission: 'inventory.adjustments.write' },
  { key: 'pay', label: 'Pay a supplier', icon: HandCoins, to: '/suppliers/balances', permission: 'accounting.payments.write' },
  { key: 'voucher', label: 'New voucher', icon: FilePlus2, to: '/accounts/voucher', permission: 'accounting.journals.write' },
];

export function QuickActions() {
  const ability = useAbility();
  const navigate = useNavigate();
  const allowed = CREATE_ACTIONS.filter((a) => canDo(ability, a.permission));
  if (allowed.length === 0) return null;

  const items: MenuProps['items'] = [
    {
      key: 'create',
      type: 'group',
      label: 'Create',
      children: allowed.map((a) => ({ key: a.key, label: a.label, icon: <a.icon size={14} strokeWidth={1.75} /> })),
    },
  ];
  const onClick: MenuProps['onClick'] = ({ key }) => {
    const a = allowed.find((x) => x.key === key);
    if (a) void navigate({ to: a.to as '/' });
  };

  return (
    <Dropdown menu={{ items, onClick }} trigger={['click']} placement="bottomRight">
      <TopbarIconButton label="Create" variant="outline" hideTooltip>
        <Plus size={16} strokeWidth={1.75} />
      </TopbarIconButton>
    </Dropdown>
  );
}
