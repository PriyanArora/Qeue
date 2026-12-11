import { Link } from 'react-router';
import { Separator } from '@/components/ui/separator';
import { Logo } from '@/components/layout/Logo';
import { PATHS } from '@/paths';

const COLUMNS: { title: string; links: [string, string][] }[] = [
  {
    title: 'Product',
    links: [
      ['Browse events', PATHS.events],
      ['Create an event', PATHS.organizerNewEvent],
      ['Organizer dashboard', PATHS.organizer],
    ],
  },
  {
    title: 'Account',
    links: [
      ['Sign in', PATHS.login],
      ['Get started', PATHS.signup],
      ['My tickets', PATHS.myRegistrations],
    ],
  },
];

export function SiteFooter() {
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
            {COLUMNS.map(({ title, links }) => (
              <div key={title}>
                <h4 className="text-sm font-medium">{title}</h4>
                <ul className="mt-3 flex flex-col gap-2">
                  {links.map(([label, to]) => (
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
        <div className="flex flex-col items-center justify-between gap-2 text-xs text-muted-foreground sm:flex-row">
          <p>© {new Date().getFullYear()} qeue</p>
          <p>A learning portfolio project</p>
        </div>
      </div>
    </footer>
  );
}
