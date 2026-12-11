import { useState, type FormEvent } from 'react';
import { Link, useLocation, useNavigate } from 'react-router';
import { AuthShell } from '@/pages/auth/AuthShell';
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Field, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Spinner } from '@/components/ui/spinner';
import { useAuth } from '@/lib/auth';
import { ApiError, errorMessage } from '@/lib/api';
import type { Role } from '@/lib/types';
import { canOpen, PATHS, ROLE_HOME, sameOriginPath } from '@/paths';

// A right password on an account whose email is not confirmed yet.
const UNVERIFIED_STATUS = 403;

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
  const [unverified, setUnverified] = useState(false);
  const [loading, setLoading] = useState(false);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setUnverified(false);
    setLoading(true);

    try {
      const user = await login(email, password);
      void navigate(destinationAfterLogin(user.role, location.state), { replace: true });
    } catch (err) {
      setError(errorMessage(err, 'Could not sign in.'));
      setUnverified(err instanceof ApiError && err.status === UNVERIFIED_STATUS);
    } finally {
      setLoading(false);
    }
  };

  return (
    <AuthShell
      title="Welcome back"
      prompt="New to qeue?"
      switchTo={PATHS.signup}
      switchLabel="Create an account"
      error={error}
      onSubmit={submit}
    >
      <title>Sign in | qeue</title>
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
        <div className="flex items-center justify-between">
          <FieldLabel htmlFor="password">Password</FieldLabel>
          <Link to={PATHS.forgotPassword} className="text-sm underline underline-offset-4">
            Forgot password?
          </Link>
        </div>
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
      {unverified ? (
        <Link to={PATHS.checkEmail} state={{ email }} className="text-sm underline underline-offset-4">
          Resend the link
        </Link>
      ) : null}
      <Button type="submit" size="lg" className="w-full" disabled={loading}>
        {loading ? <Spinner data-icon="inline-start" aria-hidden /> : null}
        Sign in
      </Button>
      {import.meta.env.DEV ? (
        <Alert>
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
