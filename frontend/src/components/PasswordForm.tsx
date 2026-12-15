import { useState } from 'react';
import { Alert, App, Button, Form, Input } from 'antd';
import { useAuth } from '@/auth/AuthProvider';
import { errorMessage, formErrors } from '@/lib/api-error';

type Values = { currentPassword: string; newPassword: string; confirm: string };

export function PasswordForm({ onDone, submitLabel = 'Change password' }: { onDone?: () => void; submitLabel?: string }) {
  const { changePassword } = useAuth();
  const { message } = App.useApp();
  const [form] = Form.useForm<Values>();
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const submit = async (v: Values) => {
    setBusy(true);
    setError(null);
    try {
      await changePassword(v.currentPassword, v.newPassword);
      form.resetFields();
      message.success('Password changed');
      onDone?.();
    } catch (err) {
      const fields = formErrors(err);
      if (fields.length) form.setFields(fields as never);
      else setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Form form={form} layout="vertical" onFinish={submit} requiredMark={false} style={{ maxWidth: 420 }}>
      {error && <Alert type="error" title={error} showIcon style={{ marginBottom: 16 }} />}
      <Form.Item name="currentPassword" label="Current password" rules={[{ required: true, message: 'Required' }]}>
        <Input.Password autoComplete="current-password" />
      </Form.Item>
      <Form.Item name="newPassword" label="New password" extra="At least 8 characters, with letters and numbers."
        rules={[{ required: true, message: 'Required' }, { min: 8, message: 'At least 8 characters' }]}>
        <Input.Password autoComplete="new-password" />
      </Form.Item>
      <Form.Item name="confirm" label="Repeat new password" dependencies={['newPassword']}
        rules={[{ required: true, message: 'Required' }, ({ getFieldValue }) => ({
          validator: (_, value) => value === getFieldValue('newPassword')
            ? Promise.resolve() : Promise.reject(new Error('The two passwords are different')),
        })]}>
        <Input.Password autoComplete="new-password" />
      </Form.Item>
      <Button type="primary" htmlType="submit" loading={busy}>{submitLabel}</Button>
    </Form>
  );
}
