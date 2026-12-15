import { useEffect, useRef, useState } from 'react';
import { Button, Form, Input, Modal, Typography } from 'antd';
import { useQuery } from '@tanstack/react-query';
import { http } from '@/lib/http';
import { errorMessage } from '@/lib/api-error';
import { useAuth } from '@/auth/AuthProvider';

const EVENTS = ['mousemove', 'mousedown', 'keydown', 'touchstart', 'wheel'] as const;

/** Locks a shared till after the idle time in Settings; the same user unlocks with their password. */
export function IdleLock() {
  const { user, logout } = useAuth();
  const { data: settings } = useQuery({
    queryKey: ['settings'],
    queryFn: () => http.get<Record<string, string>>('/settings'),
  });
  const minutes = Number(settings?.['security.auto-lock-minutes'] ?? 10);
  const [locked, setLocked] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const last = useRef(Date.now());

  useEffect(() => {
    const touch = () => {
      last.current = Date.now();
    };
    EVENTS.forEach((e) => window.addEventListener(e, touch, { passive: true }));
    const timer = window.setInterval(() => {
      if (Date.now() - last.current > minutes * 60_000) setLocked(true);
    }, 15_000);
    return () => {
      EVENTS.forEach((e) => window.removeEventListener(e, touch));
      window.clearInterval(timer);
    };
  }, [minutes]);

  const unlock = async ({ password }: { password: string }) => {
    setBusy(true);
    setError(null);
    try {
      await http.post('/auth/me/verify-password', { password });
      last.current = Date.now();
      setLocked(false);
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal open={locked} closable={false} mask={{ closable: false }} keyboard={false} footer={null} centered
      title="Screen locked" destroyOnHidden>
      <Typography.Paragraph type="secondary">
        {user?.fullName} — enter your password to continue.
      </Typography.Paragraph>
      <Form layout="vertical" onFinish={unlock} requiredMark={false}>
        <Form.Item name="password" label="Password" rules={[{ required: true, message: 'Enter your password' }]}
          validateStatus={error ? 'error' : undefined} help={error ?? undefined}>
          <Input.Password autoFocus autoComplete="current-password" />
        </Form.Item>
        <Button type="primary" htmlType="submit" block loading={busy}>Unlock</Button>
        <Button type="link" block onClick={() => void logout()} style={{ marginTop: 8 }}>
          Sign out instead
        </Button>
      </Form>
    </Modal>
  );
}
