import { useState, type FormEvent } from 'react';
import { Container, PageHeader } from '@/components/layout/Page';
import { Button } from '@/components/ui/button';
import { Card, CardContent } from '@/components/ui/card';
import { Field, FieldDescription, FieldError, FieldGroup, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Spinner } from '@/components/ui/spinner';
import { useSave } from '@/hooks/useSave';
import { client } from '@/lib/api';

export function ChangePasswordPage() {
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const { busy, run, fields } = useSave(
    (body: { currentPassword: string; newPassword: string }) =>
      client.POST('/api/auth/password/change', { body, parseAs: 'text' }),
    [],
    'Password changed.',
    'Could not change your password.',
  );

  const submit = async (e: FormEvent) => {
    e.preventDefault();

    if (await run({ currentPassword, newPassword })) {
      setCurrentPassword('');
      setNewPassword('');
    }
  };

  return (
    <Container size="md">
      <title>Change password | qeue</title>
      <PageHeader title="Change password" description="You stay signed in on this device." />
      <Card className="max-w-md">
        <CardContent>
          <form onSubmit={(e) => void submit(e)}>
            <FieldGroup>
              <Field data-invalid={!!fields.currentPassword}>
                <FieldLabel htmlFor="current-password">Current password</FieldLabel>
                <Input
                  id="current-password"
                  type="password"
                  autoComplete="current-password"
                  value={currentPassword}
                  onChange={(e) => setCurrentPassword(e.target.value)}
                  aria-invalid={!!fields.currentPassword}
                  required
                />
                <FieldError>{fields.currentPassword}</FieldError>
              </Field>
              <Field data-invalid={!!fields.newPassword}>
                <FieldLabel htmlFor="new-password">New password</FieldLabel>
                <Input
                  id="new-password"
                  type="password"
                  autoComplete="new-password"
                  value={newPassword}
                  onChange={(e) => setNewPassword(e.target.value)}
                  aria-invalid={!!fields.newPassword}
                  minLength={15}
                  required
                />
                <FieldDescription>15 to 64 characters. Common passwords are refused.</FieldDescription>
                <FieldError>{fields.newPassword}</FieldError>
              </Field>
              <Button type="submit" disabled={busy}>
                {busy ? <Spinner data-icon="inline-start" aria-hidden /> : null}
                Change password
              </Button>
            </FieldGroup>
          </form>
        </CardContent>
      </Card>
    </Container>
  );
}
