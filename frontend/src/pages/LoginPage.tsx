import { useState } from 'react';
import { Alert, Button, Form, Input, Typography } from 'antd';
import { useNavigate, useSearch } from '@tanstack/react-router';
import { useAuth } from '@/auth/AuthProvider';
import { errorMessage } from '@/lib/api-error';
import { AuthLayout } from '@/components/AuthLayout';

export function LoginPage() {
  const { login } = useAuth();
  const navigate = useNavigate();
  const search = useSearch({ from: '/login' });
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const submit = async (v: { username: string; password: string }) => {
    setBusy(true);
    setError(null);
    try {
      const me = await login(v.username.trim().toLowerCase(), v.password);
      if (me.mustChangePassword) {
        await navigate({ to: '/change-password' });
      } else if (search.redirect && search.redirect.startsWith('/')) {
        await navigate({ to: search.redirect as '/' });
      } else {
        await navigate({ to: '/' });
      }
    } catch (err) {
      setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <AuthLayout>
        <Typography.Text type="secondary" style={{ fontSize: 11, letterSpacing: '0.08em', textTransform: 'uppercase' }}>
          Welcome back
        </Typography.Text>
        <Typography.Title level={2} style={{ marginTop: 4, marginBottom: 4 }}>Sign in</Typography.Title>
        <Typography.Text type="secondary">Use the username your admin gave you.</Typography.Text>
        {error && <Alert type="error" title={error} showIcon style={{ marginTop: 20 }} />}
        <Form layout="vertical" onFinish={submit} requiredMark={false} style={{ marginTop: 20 }}>
          <Form.Item name="username" label="Username" rules={[{ required: true, message: 'Enter your username' }]}>
            <Input autoFocus autoComplete="username" autoCapitalize="none" />
          </Form.Item>
          <Form.Item name="password" label="Password" rules={[{ required: true, message: 'Enter your password' }]}>
            <Input.Password autoComplete="current-password" />
          </Form.Item>
          <Button type="primary" htmlType="submit" block size="large" loading={busy}>Sign in</Button>
        </Form>
    </AuthLayout>
  );
}
