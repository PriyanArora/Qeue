import { Link } from 'react-router';
import { Container } from '@/components/layout/Page';
import { buttonVariants } from '@/components/ui/button';
import { PATHS } from '@/paths';
import { Empty, EmptyContent, EmptyDescription, EmptyHeader, EmptyMedia, EmptyTitle } from '@/components/ui/empty';

export function NotFoundPage() {
  return (
    <StatusShell
      code="404"
      title="Page not found"
      description="The page you're looking for doesn't exist or may have moved."
      primary={{ label: 'Back to home', to: PATHS.home }}
      secondary={{ label: 'Browse events', to: PATHS.events }}
    />
  );
}

export function ForbiddenPage() {
  return (
    <StatusShell
      code="403"
      title="You don't have access"
      description="This area is for a different account role. Sign in with the right account to continue."
      primary={{ label: 'Back to home', to: PATHS.home }}
      secondary={{ label: 'Sign in', to: PATHS.login }}
    />
  );
}

function StatusShell({
  code,
  title,
  description,
  primary,
  secondary,
}: {
  code: string;
  title: string;
  description: string;
  primary: { label: string; to: string };
  secondary: { label: string; to: string };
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
        <EmptyContent className="flex-row justify-center">
          <Link to={primary.to} className={buttonVariants()}>{primary.label}</Link>
          <Link to={secondary.to} className={buttonVariants({ variant: 'outline' })}>
            {secondary.label}
          </Link>
        </EmptyContent>
      </Empty>
    </Container>
  );
}
