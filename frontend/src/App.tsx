import { useEffect } from 'react';
import { Spin } from 'antd';
import { QueryClientProvider } from '@tanstack/react-query';
import { RouterProvider } from '@tanstack/react-router';
import { AuthProvider, useAuth } from './auth/AuthProvider';
import { AbilityProvider } from './auth/AbilityProvider';
import { queryClient } from './lib/query';
import { router } from './router';
import { ThemeProvider } from './theme';

function RoutedApp() {
  const auth = useAuth();
  // Re-run the route guards when the user changes, but not while the session is
  // still being restored: the guards would see "no user" and redirect away.
  useEffect(() => {
    if (auth.status !== 'loading') void router.invalidate();
  }, [auth.status, auth.user]);

  if (auth.status === 'loading') {
    return (
      <div style={{ height: '100vh', display: 'grid', placeItems: 'center' }}>
        <Spin size="large" />
      </div>
    );
  }
  return <RouterProvider router={router} context={{ auth }} />;
}

export function App() {
  return (
    <ThemeProvider>
      <QueryClientProvider client={queryClient}>
        <AuthProvider>
          <AbilityProvider>
            <RoutedApp />
          </AbilityProvider>
        </AuthProvider>
      </QueryClientProvider>
    </ThemeProvider>
  );
}
