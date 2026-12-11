import { useEffect } from 'react';
import { Outlet, useLocation } from 'react-router';
import { buttonVariants } from '@/components/ui/button';

const MAIN_ID = 'content';
// The router gives the first page this key, so the first page keeps focus where the browser put it
const FIRST_PAGE_KEY = 'default';

/** Skip link for every page, and focus on `main` after each pathname change. */
export function RootLayout() {
  const { pathname, key } = useLocation();

  useEffect(() => {
    if (key === FIRST_PAGE_KEY) {
      return;
    }

    document.getElementById(MAIN_ID)?.focus({ preventScroll: true });
    // eslint-disable-next-line react-hooks/exhaustive-deps -- a search or hash change gives a new key but keeps focus
  }, [pathname]);

  return (
    <>
      <a href={`#${MAIN_ID}`} className={buttonVariants({ className: 'sr-only focus:not-sr-only focus:fixed focus:top-2 focus:left-2 focus:z-50' })}>
        Skip to content
      </a>
      <Outlet />
    </>
  );
}
