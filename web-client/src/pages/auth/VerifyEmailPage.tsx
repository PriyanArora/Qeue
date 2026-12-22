import { useState, type FormEvent } from 'react';
import { Link } from 'react-router';
import { AuthShell } from '@/pages/auth/AuthShell';
import { Button } from '@/components/ui/button';
import { Field, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Spinner } from '@/components/ui/spinner';
import { errorMessage, publicClient } from '@/lib/api';
import { useLinkToken } from '@/pages/auth/linkToken';
import { PATHS } from '@/paths';

const INVALID_LINK = 'This link is invalid or has expired.';

type Step = 'ready' | 'sending' | 'confirmed' | 'failed';

/** The form of the latest emailed link, started afresh when another link opens in the same tab. */
export function VerifyEmailPage() {
  const token = useLinkToken();
  return <VerifyEmailForm key={token} token={token} />;
}

function VerifyEmailForm({ token }: { token: string | null }) {
  const [step, setStep] = useState<Step>(token ? 'ready' : 'failed');
  const [error, setError] = useState<string | null>(token ? null : INVALID_LINK);
  const [password, setPassword] = useState('');

  // Only this click spends the token, so a mail scanner opening the link changes nothing.
  const submit = async (e: FormEvent) => {
    e.preventDefault();

    if (!token || step !== 'ready') {
      return;
    }

    setStep('sending');

    try {
      await publicClient.POST('/api/auth/verify', { body: { token, password }, parseAs: 'text' });
      setError(null);
      setStep('confirmed');
    } catch (err) {
      const message = errorMessage(err, INVALID_LINK);
      setError(message);
      // A wrong password leaves the link unused, so only a dead link ends the page
      setStep(message === INVALID_LINK ? 'failed' : 'ready');
    }
  };

  const confirmed = step === 'confirmed';

  return (
    <AuthShell
      title={confirmed ? 'Email confirmed' : 'Confirm your email'}
      prompt={confirmed ? 'You can sign in now.' : 'Already confirmed?'}
      switchTo={PATHS.login}
      switchLabel="Sign in"
      error={error}
      onSubmit={submit}
    >
      <title>Confirm your email | qeue</title>
      {step === 'failed' ? (
        <Link to={PATHS.checkEmail} className="text-sm underline underline-offset-4">
          Get a new link
        </Link>
      ) : null}
      {step === 'ready' || step === 'sending' ? (
        <>
          <Field>
            <FieldLabel htmlFor="password">Password</FieldLabel>
            <Input
              id="password"
              type="password"
              autoComplete="current-password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              required
            />
          </Field>
          <Button type="submit" size="lg" className="w-full" disabled={step === 'sending'}>
            {step === 'sending' ? <Spinner data-icon="inline-start" aria-hidden /> : null}
            Confirm my email
          </Button>
        </>
      ) : null}
    </AuthShell>
  );
}
