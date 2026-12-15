import { useState } from 'react';
import { Alert, Form, Input, Modal, Typography } from 'antd';
import { ShieldCheck } from 'lucide-react';
import { errorMessage } from '@/lib/api-error';
import { salesApi } from './api';

/**
 * A manager types their own username and password at the till to approve one
 * action (e.g. a big discount). Returns a single-use token valid for 2 minutes.
 */
export function ManagerApproval({ open, reason, permission, action, reference, onApproved, onCancel }: {
  open: boolean; reason: string; permission: string; action: string; reference?: string;
  onApproved: (token: string, approverName: string) => void; onCancel: () => void;
}) {
  const [form] = Form.useForm<{ username: string; password: string }>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const submit = async () => {
    const v = await form.validateFields();
    setBusy(true);
    setError(null);
    try {
      const r = await salesApi.approve({ ...v, permission, action, reference });
      form.resetFields();
      onApproved(r.overrideToken, r.approvedByName);
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal open={open} title={<span style={{ display: 'inline-flex', gap: 8, alignItems: 'center' }}><ShieldCheck size={18} /> Manager approval</span>}
      okText="Approve" onOk={() => void submit()} confirmLoading={busy} onCancel={() => { form.resetFields(); setError(null); onCancel(); }}
      destroyOnHidden width={420}>
      <Typography.Paragraph type="secondary">{reason}</Typography.Paragraph>
      {error && <Alert type="error" showIcon title={error} style={{ marginBottom: 12 }} />}
      <Form form={form} layout="vertical" requiredMark={false} onFinish={() => void submit()}>
        <Form.Item name="username" label="Manager username" rules={[{ required: true, message: 'Enter the username' }]}>
          <Input autoFocus autoComplete="off" autoCapitalize="none" />
        </Form.Item>
        <Form.Item name="password" label="Password" rules={[{ required: true, message: 'Enter the password' }]}>
          <Input.Password autoComplete="off" />
        </Form.Item>
        <button type="submit" hidden />
      </Form>
    </Modal>
  );
}
