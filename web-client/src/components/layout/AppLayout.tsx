import { Outlet, ScrollRestoration } from 'react-router';
import { LoadError } from '@/components/LoadError';
import { Container } from '@/components/layout/Page';
import { SiteHeader } from '@/components/layout/SiteHeader';
import { SiteFooter } from '@/components/layout/SiteFooter';
import { useAuth } from '@/lib/auth';

/** Standard chrome (header + footer) wrapper, restores scroll on navigation and reports a failed session check. */
export function AppLayout() {
  const { sessionError, retrySession } = useAuth();

  return (
    <div className="flex min-h-screen flex-col">
      <ScrollRestoration />
      <SiteHeader />
      <main id="content" tabIndex={-1} className="flex-1 outline-none">
        {sessionError ? (
          <Container className="pb-0">
            <LoadError message={sessionError} onRetry={retrySession} />
          </Container>
        ) : null}
        <Outlet />
      </main>
      <SiteFooter />
    </div>
  );
}
