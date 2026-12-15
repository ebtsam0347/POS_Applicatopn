import { Button, Typography } from 'antd';
import { useNavigate } from '@tanstack/react-router';
import { useAuth } from '@/auth/AuthProvider';
import { AuthLayout } from '@/components/AuthLayout';
import { PasswordForm } from '@/components/PasswordForm';

/** Shown after sign-in with a temporary password; nothing else opens until it's changed. */
export function ChangePasswordPage() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  return (
    <AuthLayout>
      <Typography.Text type="secondary" style={{ fontSize: 11, letterSpacing: '0.08em', textTransform: 'uppercase' }}>
        One more step
      </Typography.Text>
      <Typography.Title level={2} style={{ marginTop: 4, marginBottom: 4 }}>Choose a new password</Typography.Title>
      <Typography.Paragraph type="secondary">
        Hi {user?.fullName}. You signed in with a temporary password; set your own to continue.
      </Typography.Paragraph>
      <PasswordForm submitLabel="Save and continue" onDone={() => void navigate({ to: '/' })} />
      <Button type="link" style={{ paddingInline: 0, marginTop: 12 }} onClick={() => void logout()}>
        Sign out
      </Button>
    </AuthLayout>
  );
}
