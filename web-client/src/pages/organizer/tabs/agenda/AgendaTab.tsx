import { eventPermissions } from '@/lib/eventPermissions';
import { useEventContext } from '@/pages/organizer/eventContext';
import { SessionsSection } from '@/pages/organizer/tabs/agenda/SessionsSection';
import { SpeakersSection } from '@/pages/organizer/tabs/agenda/SpeakersSection';

export function AgendaTab() {
  const { event } = useEventContext();
  const editable = eventPermissions(event).canEditAgendaAndSurveys;

  return (
    <div className="flex flex-col gap-12">
      <SpeakersSection eventId={event.id} editable={editable} />
      <SessionsSection eventId={event.id} timezone={event.timezone} editable={editable} />
    </div>
  );
}
