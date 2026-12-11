import { useLocation } from 'react-router';
import { EmailLinkForm } from '@/pages/auth/EmailLinkForm';
import { publicClient } from '@/lib/api';

/** The email sign-up or login handed over in navigation state, or empty. */
function emailFrom(state: unknown): string {
  return state && typeof state === 'object' && 'email' in state && typeof state.email === 'string' ? state.email : '';
}

export function CheckEmailPage() {
  const location = useLocation();

  return (
    <EmailLinkForm
      title="Check your email"
      pageTitle="Check your email | qeue"
      prompt="Already confirmed?"
      intro="If this email still needs confirming, a link is on its way. The link works once and expires in 24 hours."
      sentMessage="If that account needs it, a new link is on its way."
      submitLabel="Resend the link"
      failure="Could not send a new link."
      initialEmail={emailFrom(location.state)}
      outline
      send={(email) => publicClient.POST('/api/auth/verify/resend', { body: { email }, parseAs: 'text' })}
    />
  );
}
