import type { FormEvent, ReactNode } from 'react';
import { Link } from 'react-router';
import { AlertCircleIcon, CheckIcon } from 'lucide-react';
import { Logo } from '@/components/layout/Logo';
import { Alert, AlertTitle } from '@/components/ui/alert';
import { FieldGroup } from '@/components/ui/field';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';

const PITCH = [
  'Publish events and never oversell capacity',
  'Issue tickets and check attendees in at the door',
  'Measure turnout with live analytics and surveys',
];

/** Two-pane auth form: the card with its switch link, error and fields on the left, brand panel on the right. */
export function AuthShell({
  title,
  prompt,
  switchTo,
  switchLabel,
  error,
  onSubmit,
  children,
}: {
  title: string;
  prompt: string;
  switchTo: string;
  switchLabel: string;
  error: string | null;
  onSubmit: (e: FormEvent) => Promise<void>;
  children: ReactNode;
}) {
  return (
    <div className="grid min-h-screen bg-background lg:grid-cols-2">
      <main id="content" tabIndex={-1} className="flex flex-col px-4 py-8 outline-none sm:px-10 lg:px-16">
        <Logo />
        <div className="flex flex-1 items-center py-10">
          <Card className="mx-auto w-full max-w-sm">
            <CardHeader>
              {/* CardTitle renders a div, so the heading level comes from the h1 inside it. */}
              <CardTitle>
                <h1 className="text-2xl">{title}</h1>
              </CardTitle>
              <CardDescription>
                {prompt}{' '}
                <Link to={switchTo} className="underline underline-offset-4 hover:text-foreground">
                  {switchLabel}
                </Link>
              </CardDescription>
            </CardHeader>
            <CardContent>
              <form onSubmit={(e) => void onSubmit(e)}>
                <FieldGroup>
                  {error ? (
                    <Alert variant="destructive">
                      <AlertCircleIcon />
                      <AlertTitle>{error}</AlertTitle>
                    </Alert>
                  ) : null}
                  {children}
                </FieldGroup>
              </form>
            </CardContent>
          </Card>
        </div>
      </main>

      <aside className="hidden flex-col justify-between border-l bg-muted/30 p-14 lg:flex">
        <p className="font-mono text-xs uppercase tracking-widest text-muted-foreground">
          Event operations platform
        </p>
        <div>
          <h2 className="max-w-md text-3xl font-semibold leading-tight tracking-tight">
            The exact way to build, publish, and run your events.
          </h2>
          <ul className="mt-8 flex flex-col gap-3">
            {PITCH.map((p) => (
              <li key={p} className="flex items-center gap-3 text-sm text-muted-foreground">
                <CheckIcon className="size-4" aria-hidden />
                {p}
              </li>
            ))}
          </ul>
        </div>
        <p className="text-xs text-muted-foreground">© {new Date().getFullYear()} qeue</p>
      </aside>
    </div>
  );
}
