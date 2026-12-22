import { Link } from 'react-router';
import { Separator } from '@/components/ui/separator';
import { Logo } from '@/components/layout/Logo';
import { useAuth } from '@/lib/auth';
import { navLinks, PATHS } from '@/paths';

const SIGNED_OUT_LINKS = [
  { label: 'Sign in', to: PATHS.login },
  { label: 'Get started', to: PATHS.signup },
];

export function SiteFooter() {
  const { user, isSignedOut } = useAuth();
  const columns = [
    { title: 'Explore', links: navLinks(user?.role ?? null) },
    ...(isSignedOut ? [{ title: 'Account', links: SIGNED_OUT_LINKS }] : []),
  ];

  return (
    <footer className="border-t">
      <div className="mx-auto max-w-7xl px-4 py-12 sm:px-6 lg:px-8">
        <div className="flex flex-col justify-between gap-10 md:flex-row">
          <div className="max-w-xs">
            <Logo />
            <p className="mt-4 text-sm text-muted-foreground">
              Build, publish, and run events end to end: registration, tickets, check-in,
              analytics, and surveys in one place.
            </p>
          </div>
          <div className="grid grid-cols-2 gap-10">
            {columns.map(({ title, links }) => (
              <div key={title}>
                <h2 className="text-sm font-medium">{title}</h2>
                <ul className="mt-3 flex flex-col gap-2">
                  {links.map(({ label, to }) => (
                    <li key={to}>
                      <Link to={to} className="text-sm text-muted-foreground hover:text-foreground">
                        {label}
                      </Link>
                    </li>
                  ))}
                </ul>
              </div>
            ))}
          </div>
        </div>
        <Separator className="my-8" />
        <p className="text-xs text-muted-foreground">© {new Date().getFullYear()} qeue</p>
      </div>
    </footer>
  );
}
