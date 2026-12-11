import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { api, ApiError } from '@/lib/api';
import { eventQueries, organizerEvents } from '@/pages/organizer/eventQueries';
import type { EventRequest } from '@/lib/types';
import { useEventContext } from '@/pages/organizer/eventContext';
import { EventForm } from '@/pages/organizer/EventForm';
import { eventPermissions } from '@/lib/eventPermissions';

export function EventEditTab() {
  const { event } = useEventContext();
  const queryClient = useQueryClient();
  const editable = eventPermissions(event).canEditDetailsAndSetup;
  const [serverErrors, setServerErrors] = useState<Record<string, string>>({});
  const update = api.useMutation('put', '/api/organizer/events/{eventId}', {
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: eventQueries(event.id).event.queryKey }),
        queryClient.invalidateQueries({ queryKey: organizerEvents.queryKey }),
      ]),
  });

  const save = async (body: EventRequest) => {
    setServerErrors({});

    try {
      await update.mutateAsync({ params: { path: { eventId: event.id } }, body });
      toast.success('Event details saved.');
    } catch (err) {
      if (err instanceof ApiError) {
        toast.error(err.message);

        if (err.fields) {
          setServerErrors(err.fields);
        }
      } else {
        toast.error('Could not save changes.');
      }
    }
  };

  return (
    <div className="flex max-w-3xl flex-col gap-4">
      <div>
        <h2 className="text-base font-semibold">Event details</h2>
        <p className="text-sm text-muted-foreground">
          {editable
            ? 'Update the core information attendees see.'
            : 'Details can no longer be changed once the event is published or cancelled.'}
        </p>
      </div>
      <EventForm key={event.updatedAt} initial={event} submitLabel="Save changes" onSubmit={save} serverErrors={serverErrors} readOnly={!editable} />
    </div>
  );
}
