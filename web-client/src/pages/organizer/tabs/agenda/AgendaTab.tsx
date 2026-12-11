import { organizerApi } from '@/lib/api';
import { useApi } from '@/hooks/useApi';
import { useEventContext } from '@/pages/organizer/eventContext';
import { SessionsSection } from '@/pages/organizer/tabs/agenda/SessionsSection';
import { SpeakersSection } from '@/pages/organizer/tabs/agenda/SpeakersSection';

export function AgendaTab() {
  const { event } = useEventContext();
  const speakersState = useApi((s) => organizerApi.speakers(event.id, s), [event.id]);
  const sessionsState = useApi((s) => organizerApi.sessions(event.id, s), [event.id]);

  return (
    <div className="flex flex-col gap-12">
      <SpeakersSection eventId={event.id} state={speakersState} onChange={() => sessionsState.reload()} />
      <SessionsSection
        eventId={event.id}
        timezone={event.timezone}
        state={sessionsState}
        speakers={speakersState.data ?? []}
      />
    </div>
  );
}
