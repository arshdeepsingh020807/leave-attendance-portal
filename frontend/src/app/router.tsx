import { Outlet, ScrollRestoration, type RouteObject } from 'react-router';
import { AuthProvider } from '@/auth/AuthProvider';
import { authRoutes } from '@/features/auth/routes';
import { AppErrorPage, NotFoundPage } from './pages';
import { RequireAuth } from './guards';
import { features } from './registry';
import { AppShell } from './shell/AppShell';

function RootLayout() {
  return (
    <AuthProvider>
      <ScrollRestoration />
      <Outlet />
    </AuthProvider>
  );
}

/** Route tree shared by the browser router and the tests. */
export const routes: RouteObject[] = [
  {
    element: <RootLayout />,
    errorElement: <AppErrorPage />,
    children: [
      ...authRoutes,
      {
        path: '/',
        element: (
          <RequireAuth>
            <AppShell />
          </RequireAuth>
        ),
        children: [
          {
            // Page errors render inside the shell so navigation stays available.
            errorElement: <AppErrorPage />,
            children: [...features.flatMap((feature) => feature.routes), { path: '*', element: <NotFoundPage /> }],
          },
        ],
      },
    ],
  },
];
