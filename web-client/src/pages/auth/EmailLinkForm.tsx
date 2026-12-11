import { useState, type FormEvent } from 'react';
import { AuthShell } from '@/pages/auth/AuthShell';
import { Alert, AlertTitle } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Field, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Spinner } from '@/components/ui/spinner';
import { errorMessage } from '@/lib/api';
import { PATHS } from '@/paths';

/** An email form that asks for a link and answers the same for any email, since the server does too. */
export function EmailLinkForm({
  title,
  pageTitle,
  prompt,
  intro,
  sentMessage,
  submitLabel,
  failure,
  initialEmail = '',
  outline = false,
  send,
}: {
  title: string;
  pageTitle: string;
  prompt: string;
  intro: string;
  sentMessage: string;
  submitLabel: string;
  failure: string;
  initialEmail?: string;
  outline?: boolean;
  send: (email: string) => Promise<unknown>;
}) {
  const [email, setEmail] = useState(initialEmail);
  const [error, setError] = useState<string | null>(null);
  const [sent, setSent] = useState(false);
  const [loading, setLoading] = useState(false);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setSent(false);
    setLoading(true);

    try {
      await send(email);
      setSent(true);
    } catch (err) {
      setError(errorMessage(err, failure));
    } finally {
      setLoading(false);
    }
  };

  return (
    <AuthShell title={title} prompt={prompt} switchTo={PATHS.login} switchLabel="Sign in" error={error} onSubmit={submit}>
      <title>{pageTitle}</title>
      <p className="text-sm text-muted-foreground">{intro}</p>
      {sent ? (
        <Alert>
          <AlertTitle>{sentMessage}</AlertTitle>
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
      <Button type="submit" size="lg" variant={outline ? 'outline' : 'default'} className="w-full" disabled={loading}>
        {loading ? <Spinner data-icon="inline-start" aria-hidden /> : null}
        {submitLabel}
      </Button>
    </AuthShell>
  );
}
