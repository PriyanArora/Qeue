import type { ReactNode } from 'react';
import { Link } from 'react-router';
import { Container } from '@/components/layout/Page';
import { Button, buttonVariants } from '@/components/ui/button';
import { PATHS } from '@/paths';
import { Empty, EmptyContent, EmptyDescription, EmptyHeader, EmptyMedia, EmptyTitle } from '@/components/ui/empty';

export function NotFoundPage() {
  return (
    <StatusShell
      code="404"
      title="Page not found"
      description="The page you're looking for doesn't exist or may have moved."
    >
      <Link to={PATHS.home} className={buttonVariants()}>Back to home</Link>
      <Link to={PATHS.events} className={buttonVariants({ variant: 'outline' })}>Browse events</Link>
    </StatusShell>
  );
}

export function ForbiddenPage() {
  return (
    <StatusShell
      code="403"
      title="You don't have access"
      description="This area is for a different account role. Sign in with the right account to continue."
    >
      <Link to={PATHS.home} className={buttonVariants()}>Back to home</Link>
      <Link to={PATHS.login} className={buttonVariants({ variant: 'outline' })}>Sign in</Link>
    </StatusShell>
  );
}

/** Replaces the whole app when a route fails to load or render, so it brings its own `main`. */
export function RouteErrorPage() {
  return (
    <main id="content" tabIndex={-1} className="outline-none">
      <StatusShell
        code="!"
        title="Something went wrong"
        description="This page failed to load. Reload to get the latest version of the app."
      >
        <Button onClick={() => window.location.reload()}>Reload</Button>
      </StatusShell>
    </main>
  );
}

function StatusShell({
  code,
  title,
  description,
  children,
}: {
  code: string;
  title: string;
  description: string;
  children: ReactNode;
}) {
  return (
    <Container className="flex min-h-[70vh] items-center">
      <title>{`${title} | qeue`}</title>
      <Empty>
        <EmptyHeader>
          <EmptyMedia className="font-mono text-6xl font-medium text-muted-foreground">{code}</EmptyMedia>
          <EmptyTitle>{title}</EmptyTitle>
          <EmptyDescription>{description}</EmptyDescription>
        </EmptyHeader>
        <EmptyContent className="flex-row justify-center">{children}</EmptyContent>
      </Empty>
    </Container>
  );
}
