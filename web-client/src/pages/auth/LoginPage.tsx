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

interface LocationState {
  from?: string;
}

const ATTENDEE_ONLY = /^\/(my\/|events\/[^/]+\/register)/;

/** Return to the page the user came from, unless their role cannot open it. */
function destinationAfterLogin(role: Role, from: string | undefined): string {
  const canOpen = from && (role === 'ORGANIZER' ? !ATTENDEE_ONLY.test(from) : !from.startsWith('/organizer'));
  return canOpen ? from : role === 'ORGANIZER' ? '/organizer' : '/events';
}

export function LoginPage() {
  const { login } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const from = (location.state as LocationState | null)?.from;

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
      void navigate(destinationAfterLogin(user.role, from), { replace: true });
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
          <Link to="/signup" className="underline underline-offset-4 hover:text-foreground">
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
