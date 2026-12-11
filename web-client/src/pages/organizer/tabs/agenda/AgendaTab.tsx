import { useEventContext } from '@/pages/organizer/eventContext';
import { SessionsSection } from '@/pages/organizer/tabs/agenda/SessionsSection';
import { SpeakersSection } from '@/pages/organizer/tabs/agenda/SpeakersSection';

export function AgendaTab() {
  const { event } = useEventContext();

  return (
    <div className="flex flex-col gap-12">
      <SpeakersSection eventId={event.id} />
      <SessionsSection eventId={event.id} timezone={event.timezone} />
    </div>
  );
}
