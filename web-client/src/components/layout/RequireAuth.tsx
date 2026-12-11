import { Navigate, Outlet, useLocation } from 'react-router';
import { useAuth } from '@/lib/auth';
import type { Role } from '@/lib/types';
import { PageLoading } from '@/components/layout/Page';
import { PATHS } from '@/paths';

/** Guards routes by authentication and (optionally) a required role. */
export function RequireAuth({ role }: { role?: Role }) {
  const { isAuthenticated, user, loading } = useAuth();
  const location = useLocation();

  if (loading) {
    return <PageLoading label="Checking your session…" />;
  }

  if (!isAuthenticated) {
    return <Navigate to={PATHS.login} state={{ from: location.pathname + location.search }} replace />;
  }

  if (role && user?.role !== role) {
    return <Navigate to={PATHS.forbidden} replace />;
  }

  return <Outlet />;
}
