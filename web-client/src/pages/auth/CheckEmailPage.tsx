import { useState, type FormEvent } from 'react';
import { useLocation } from 'react-router';
import { AuthShell } from '@/pages/auth/AuthShell';
import { Alert, AlertTitle } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Field, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Spinner } from '@/components/ui/spinner';
import { errorMessage, publicClient } from '@/lib/api';
import { PATHS } from '@/paths';

/** The email sign-up or login handed over in navigation state, or empty. */
function emailFrom(state: unknown): string {
  return state && typeof state === 'object' && 'email' in state && typeof state.email === 'string' ? state.email : '';
}

export function CheckEmailPage() {
  const location = useLocation();

  const [email, setEmail] = useState(() => emailFrom(location.state));
  const [error, setError] = useState<string | null>(null);
  const [sent, setSent] = useState(false);
  const [loading, setLoading] = useState(false);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setSent(false);
    setLoading(true);

    try {
      // The answer is the same empty 202 for any email.
      await publicClient.POST('/api/auth/verify/resend', { body: { email }, parseAs: 'text' });
      setSent(true);
    } catch (err) {
      setError(errorMessage(err, 'Could not send a new link.'));
    } finally {
      setLoading(false);
    }
  };

  return (
    <AuthShell
      title="Check your email"
      prompt="Already confirmed?"
      switchTo={PATHS.login}
      switchLabel="Sign in"
      error={error}
      onSubmit={submit}
    >
      <title>Check your email | qeue</title>
      <p className="text-sm text-muted-foreground">
        If this email is new to qeue, a link to confirm it is on its way. The link works once and expires in 24 hours.
      </p>
      {sent ? (
        <Alert>
          <AlertTitle>If that account needs it, a new link is on its way.</AlertTitle>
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
      <Button type="submit" size="lg" variant="outline" className="w-full" disabled={loading}>
        {loading ? <Spinner data-icon="inline-start" aria-hidden /> : null}
        Resend the link
      </Button>
    </AuthShell>
  );
}
