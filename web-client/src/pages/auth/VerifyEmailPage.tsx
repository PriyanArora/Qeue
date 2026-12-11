import { useState, type FormEvent } from 'react';
import { Link, useLocation } from 'react-router';
import { AuthShell } from '@/pages/auth/AuthShell';
import { Button } from '@/components/ui/button';
import { Spinner } from '@/components/ui/spinner';
import { errorMessage, publicClient } from '@/lib/api';
import { PATHS } from '@/paths';

const INVALID_LINK = 'This link is invalid or has expired.';

type Step = 'ready' | 'sending' | 'confirmed' | 'failed';

/** The token from the link's `#token=` fragment, which never reaches a server log. */
function tokenFrom(hash: string): string | null {
  return new URLSearchParams(hash.slice(1)).get('token') || null;
}

export function VerifyEmailPage() {
  const { hash } = useLocation();
  const token = tokenFrom(hash);

  const [step, setStep] = useState<Step>(token ? 'ready' : 'failed');
  const [error, setError] = useState<string | null>(token ? null : INVALID_LINK);

  // Only this click spends the token, so a mail scanner opening the link changes nothing.
  const submit = async (e: FormEvent) => {
    e.preventDefault();

    if (!token || step !== 'ready') {
      return;
    }

    setStep('sending');

    try {
      await publicClient.POST('/api/auth/verify', { body: { token }, parseAs: 'text' });
      setStep('confirmed');
    } catch (err) {
      setError(errorMessage(err, INVALID_LINK));
      setStep('failed');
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
        <Button type="submit" size="lg" className="w-full" disabled={step === 'sending'}>
          {step === 'sending' ? <Spinner data-icon="inline-start" aria-hidden /> : null}
          Confirm my email
        </Button>
      ) : null}
    </AuthShell>
  );
}
