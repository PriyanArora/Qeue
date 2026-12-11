import { Outlet, ScrollRestoration } from 'react-router';
import { SiteHeader } from '@/components/layout/SiteHeader';
import { SiteFooter } from '@/components/layout/SiteFooter';

/** Standard chrome (header + footer) wrapper, restores scroll on navigation. */
export function AppLayout() {
  return (
    <div className="flex min-h-screen flex-col">
      <ScrollRestoration />
      <SiteHeader />
      <main id="content" tabIndex={-1} className="flex-1 outline-none">
        <Outlet />
      </main>
      <SiteFooter />
    </div>
  );
}
