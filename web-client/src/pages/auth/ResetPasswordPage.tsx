import { useState, type FormEvent } from 'react';
import { Link } from 'react-router';
import { AuthShell } from '@/pages/auth/AuthShell';
import { Button } from '@/components/ui/button';
import { Field, FieldDescription, FieldError, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Spinner } from '@/components/ui/spinner';
import { ApiError, errorMessage, publicClient } from '@/lib/api';
import { useLinkToken } from '@/pages/auth/linkToken';
import { PATHS } from '@/paths';

const INVALID_LINK = 'This link is invalid or has expired.';

type Step = 'ready' | 'sending' | 'changed' | 'failed';

/** The form of the latest emailed link, started afresh when another link opens in the same tab. */
export function ResetPasswordPage() {
  const token = useLinkToken();
  return <ResetPasswordForm key={token} token={token} />;
}

function ResetPasswordForm({ token }: { token: string | null }) {
  const [step, setStep] = useState<Step>(token ? 'ready' : 'failed');
  const [error, setError] = useState<string | null>(token ? null : INVALID_LINK);
  const [fieldError, setFieldError] = useState<string | undefined>();
  const [password, setPassword] = useState('');

  // Only this submit spends the token, so a mail scanner opening the link changes nothing.
  const submit = async (e: FormEvent) => {
    e.preventDefault();

    if (!token || step !== 'ready') {
      return;
    }

    setError(null);
    setFieldError(undefined);
    setStep('sending');

    try {
      await publicClient.POST('/api/auth/password/reset', { body: { token, password }, parseAs: 'text' });
      setStep('changed');
    } catch (err) {
      const passwordError = err instanceof ApiError ? err.fields?.password : undefined;
      const message = passwordError ? null : errorMessage(err, INVALID_LINK);
      setFieldError(passwordError);
      setError(message);
      // Any other failure leaves the link unused, so only a dead link ends the page
      setStep(message === INVALID_LINK ? 'failed' : 'ready');
    }
  };

  const changed = step === 'changed';

  return (
    <AuthShell
      title={changed ? 'Password changed' : 'Set a new password'}
      prompt={changed ? 'You can sign in with it now.' : 'Remembered it?'}
      switchTo={PATHS.login}
      switchLabel="Sign in"
      error={error}
      onSubmit={submit}
    >
      <title>Reset password | qeue</title>
      {step === 'failed' ? (
        <Link to={PATHS.forgotPassword} className="text-sm underline underline-offset-4">
          Get a new link
        </Link>
      ) : null}
      {step === 'ready' || step === 'sending' ? (
        <>
          <Field data-invalid={!!fieldError}>
            <FieldLabel htmlFor="password">New password</FieldLabel>
            <Input
              id="password"
              type="password"
              autoComplete="new-password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              aria-invalid={!!fieldError}
              minLength={15}
              required
            />
            <FieldDescription>15 to 64 characters. Common passwords are refused.</FieldDescription>
            <FieldError>{fieldError}</FieldError>
          </Field>
          <Button type="submit" size="lg" className="w-full" disabled={step === 'sending'}>
            {step === 'sending' ? <Spinner data-icon="inline-start" aria-hidden /> : null}
            Set new password
          </Button>
        </>
      ) : null}
    </AuthShell>
  );
}
