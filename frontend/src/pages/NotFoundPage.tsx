import { Button, Result } from 'antd';
import { Link } from '@tanstack/react-router';

export function NotFoundPage() {
  return (
    <Result status="404" title="Page not found" subTitle="This page doesn't exist or was moved."
      extra={<Link to="/"><Button type="primary">Go to dashboard</Button></Link>} />
  );
}
