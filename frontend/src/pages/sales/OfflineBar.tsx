import { App, Button, Flex, Popover, Typography, theme } from 'antd';
import { CloudOff, RefreshCw, Trash2 } from 'lucide-react';
import { dateTime, rupees } from '@/lib/format';
import type { OfflineQueue } from './offline';

/**
 * Shown under the till header when the server can't be reached or sales made
 * offline are still waiting to be sent.
 */
export function OfflineBar({ offline }: { offline: OfflineQueue }) {
  const { token } = theme.useToken();
  const { modal } = App.useApp();
  const { queue, online, sending, sendNow, remove } = offline;
  if (online && queue.length === 0) return null;
  const failed = queue.filter((q) => q.error);
  const bad = !online || failed.length > 0;
  const list = (
    <div style={{ maxWidth: 420, maxHeight: 360, overflow: 'auto' }}>
      {queue.map((q) => (
        <Flex key={q.ref} justify="space-between" align="flex-start" gap={12} style={{ padding: '8px 0', borderTop: `1px solid ${token.colorBorderSecondary}` }}>
          <div>
            <strong>{q.ref}</strong> · {rupees(q.receipt.total)}
            <div style={{ fontSize: 12, color: token.colorTextSecondary }}>{dateTime(q.receipt.soldAt)} · {q.receipt.lines.length} item(s)</div>
            {q.error && <div style={{ fontSize: 12, color: token.colorError }}>{q.error}</div>}
          </div>
          {q.error && (
            <Button size="small" type="text" danger icon={<Trash2 size={14} />} aria-label="Remove"
              onClick={() => modal.confirm({
                title: `Remove ${q.ref}?`,
                content: 'It will not reach the books. Enter it again at the till if the customer really bought it.',
                okText: 'Remove', okButtonProps: { danger: true }, onOk: () => remove(q.ref),
              })} />
          )}
        </Flex>
      ))}
    </div>
  );
  return (
    <Flex align="center" gap={12} wrap style={{
      padding: '8px 20px', background: bad ? token.colorWarningBg : token.colorInfoBg,
      borderBottom: `1px solid ${bad ? token.colorWarningBorder : token.colorInfoBorder}`,
    }}>
      <CloudOff size={18} color={bad ? token.colorWarning : token.colorInfo} />
      <Typography.Text strong>
        {online ? 'Back online' : 'Server not reachable: selling offline (cash, card and wallet only)'}
      </Typography.Text>
      {queue.length > 0 && (
        <Popover content={list} title="Sales kept on this till" trigger="click">
          <Button size="small">{queue.length} sale{queue.length === 1 ? '' : 's'} waiting{failed.length ? ` · ${failed.length} refused` : ''}</Button>
        </Popover>
      )}
      <Typography.Text type="secondary" style={{ fontSize: 12 }}>Keep this page open; don't reload it until the server is back.</Typography.Text>
      <div style={{ flex: 1 }} />
      {queue.length > 0 && (
        <Button size="small" icon={<RefreshCw size={14} />} loading={sending} onClick={() => void sendNow()}>Send now</Button>
      )}
    </Flex>
  );
}
