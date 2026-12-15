import { Outlet } from '@tanstack/react-router';
import { AppShell } from '@/surfaces/AppShell';
import { IdleLock } from '@/components/IdleLock';

/** Every signed-in page: sidebar + topbar + footer around the page, plus the idle screen lock. */
export function AppLayout() {
  return (
    <>
      <AppShell>
        <div style={{ maxWidth: 1320, margin: '0 auto' }}>
          <Outlet />
        </div>
      </AppShell>
      <IdleLock />
    </>
  );
}
