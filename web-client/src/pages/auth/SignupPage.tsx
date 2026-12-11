import { useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router';
import { AlertCircleIcon, CalendarCogIcon, TicketIcon } from 'lucide-react';
import { AuthShell } from '@/pages/auth/AuthShell';
import { Alert, AlertTitle } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import {
  Field,
  FieldContent,
  FieldDescription,
  FieldError,
  FieldGroup,
  FieldLabel,
  FieldLegend,
  FieldSet,
  FieldTitle,
} from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { RadioGroup, RadioGroupItem } from '@/components/ui/radio-group';
import { Spinner } from '@/components/ui/spinner';
import { useAuth } from '@/lib/auth';
import { ApiError } from '@/lib/api';
import type { Role } from '@/lib/types';
import { PATHS, ROLE_HOME } from '@/paths';

export function SignupPage() {
  const { register } = useAuth();
  const navigate = useNavigate();

  const [role, setRole] = useState<Role>('ATTENDEE');
  const [displayName, setDisplayName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [fields, setFields] = useState<Record<string, string | undefined>>({});
  const [loading, setLoading] = useState(false);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setFields({});
    setLoading(true);

    try {
      const user = await register({ email, password, displayName, role });
      void navigate(ROLE_HOME[user.role], { replace: true });
    } catch (err) {
      if (err instanceof ApiError) {
        setError(err.message);

        // The UTF-8 byte-limit error arrives under its own key, so it is shown on the password field.
        if (err.fields) {
          setFields({ password: err.fields.passwordWithinBcryptLimit, ...err.fields });
        }
      } else {
        setError('Could not create your account.');
      }
    } finally {
      setLoading(false);
    }
  };

  return (
    <AuthShell
      title="Create your account"
      subtitle={
        <>
          Already have one?{' '}
          <Link to={PATHS.login} className="underline underline-offset-4 hover:text-foreground">
            Sign in
          </Link>
        </>
      }
    >
      <title>Sign up | qeue</title>
      <form onSubmit={(e) => void submit(e)}>
        <FieldGroup>
          {error ? (
            <Alert variant="destructive">
              <AlertCircleIcon />
              <AlertTitle>{error}</AlertTitle>
            </Alert>
          ) : null}

          <FieldSet>
            <FieldLegend variant="label">I want to…</FieldLegend>
            <RadioGroup value={role} onValueChange={(v) => setRole(v === 'ORGANIZER' ? 'ORGANIZER' : 'ATTENDEE')}>
              <FieldLabel htmlFor="role-attendee">
                <Field orientation="horizontal">
                  <FieldContent>
                    <FieldTitle>
                      <TicketIcon className="size-4" aria-hidden />
                      Attend events
                    </FieldTitle>
                    <FieldDescription>Register &amp; get tickets</FieldDescription>
                  </FieldContent>
                  <RadioGroupItem value="ATTENDEE" id="role-attendee" />
                </Field>
              </FieldLabel>
              <FieldLabel htmlFor="role-organizer">
                <Field orientation="horizontal">
                  <FieldContent>
                    <FieldTitle>
                      <CalendarCogIcon className="size-4" aria-hidden />
                      Organize events
                    </FieldTitle>
                    <FieldDescription>Build &amp; run events</FieldDescription>
                  </FieldContent>
                  <RadioGroupItem value="ORGANIZER" id="role-organizer" />
                </Field>
              </FieldLabel>
            </RadioGroup>
          </FieldSet>

          <Field data-invalid={!!fields.displayName}>
            <FieldLabel htmlFor="name">Full name</FieldLabel>
            <Input
              id="name"
              autoComplete="name"
              placeholder="Jane Doe"
              value={displayName}
              onChange={(e) => setDisplayName(e.target.value)}
              aria-invalid={!!fields.displayName}
              required
            />
            <FieldError>{fields.displayName}</FieldError>
          </Field>
          <Field data-invalid={!!fields.email}>
            <FieldLabel htmlFor="email">Email</FieldLabel>
            <Input
              id="email"
              type="email"
              autoComplete="email"
              placeholder="you@example.com"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              aria-invalid={!!fields.email}
              required
            />
            <FieldError>{fields.email}</FieldError>
          </Field>
          <Field data-invalid={!!fields.password}>
            <FieldLabel htmlFor="password">Password</FieldLabel>
            <Input
              id="password"
              type="password"
              autoComplete="new-password"
              placeholder="••••••••"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              aria-invalid={!!fields.password}
              minLength={8}
              required
            />
            <FieldDescription>At least 8 characters.</FieldDescription>
            <FieldError>{fields.password}</FieldError>
          </Field>
          <Button type="submit" size="lg" className="w-full" disabled={loading}>
            {loading ? <Spinner data-icon="inline-start" aria-hidden /> : null}
            Create account
          </Button>
        </FieldGroup>
      </form>
    </AuthShell>
  );
}
