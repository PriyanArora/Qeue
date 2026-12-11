import { EmailLinkForm } from '@/pages/auth/EmailLinkForm';
import { publicClient } from '@/lib/api';

export function ForgotPasswordPage() {
  return (
    <EmailLinkForm
      title="Forgot your password?"
      pageTitle="Forgot password | qeue"
      prompt="Remembered it?"
      intro="We will email you a link to set a new password. The link works once and expires in 1 hour."
      sentMessage="If an account uses this email, a reset link is on its way."
      submitLabel="Send reset link"
      failure="Could not send a reset link."
      send={(email) => publicClient.POST('/api/auth/password/forgot', { body: { email }, parseAs: 'text' })}
    />
  );
}
