import { useState, type FormEvent } from 'react';
import { Link, useLocation, useNavigate } from 'react-router';
import { AlertCircleIcon } from 'lucide-react';
import { AuthShell } from '@/pages/auth/AuthShell';
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Field, FieldGroup, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Spinner } from '@/components/ui/spinner';
import { useAuth } from '@/lib/auth';
import { errorMessage } from '@/lib/api';
import type { Role } from '@/lib/types';
import { canOpen, PATHS, ROLE_HOME, sameOriginPath } from '@/paths';

/** Return to the same-origin page the user came from, unless their role cannot open it. */
function destinationAfterLogin(role: Role, state: unknown): string {
  const from = state && typeof state === 'object' && 'from' in state ? sameOriginPath(state.from) : null;
  return from && canOpen(role, from) ? from : ROLE_HOME[role];
}

export function LoginPage() {
  const { login } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setLoading(true);

    try {
      const user = await login(email, password);
      void navigate(destinationAfterLogin(user.role, location.state), { replace: true });
    } catch (err) {
      setError(errorMessage(err, 'Could not sign in.'));
    } finally {
      setLoading(false);
    }
  };

  return (
    <AuthShell
      title="Welcome back"
      subtitle={
        <>
          New to qeue?{' '}
          <Link to={PATHS.signup} className="underline underline-offset-4 hover:text-foreground">
            Create an account
          </Link>
        </>
      }
    >
      <title>Sign in | qeue</title>
      <form onSubmit={(e) => void submit(e)}>
        <FieldGroup>
          {error ? (
            <Alert variant="destructive">
              <AlertCircleIcon />
              <AlertTitle>{error}</AlertTitle>
            </Alert>
          ) : null}
          <Field>
            <FieldLabel htmlFor="email">Email</FieldLabel>
            <Input
              id="email"
              type="email"
              autoComplete="email"
              placeholder="you@example.com"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              required
            />
          </Field>
          <Field>
            <FieldLabel htmlFor="password">Password</FieldLabel>
            <Input
              id="password"
              type="password"
              autoComplete="current-password"
              placeholder="••••••••"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              required
            />
          </Field>
          <Button type="submit" size="lg" className="w-full" disabled={loading}>
            {loading ? <Spinner data-icon="inline-start" aria-hidden /> : null}
            Sign in
          </Button>
        </FieldGroup>
      </form>

      {import.meta.env.DEV ? (
        <Alert className="mt-6">
          <AlertTitle>Local demo accounts</AlertTitle>
          <AlertDescription className="font-mono text-xs">
            Organizer: organizer@qeue.local
            <br />
            Attendee: attendee@qeue.local
            <br />
            Password: LocalDevPassword1!
          </AlertDescription>
        </Alert>
      ) : null}
    </AuthShell>
  );
}
