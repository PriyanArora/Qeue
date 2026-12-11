import { useState } from 'react';
import { toast } from 'sonner';
import { organizerApi, ApiError } from '@/lib/api';
import type { EventRequest } from '@/lib/types';
import { useEventContext } from '@/pages/organizer/eventContext';
import { EventForm } from '@/pages/organizer/EventForm';

export function EventEditTab() {
  const { event, reload } = useEventContext();
  const [serverErrors, setServerErrors] = useState<Record<string, string>>({});

  const save = async (body: EventRequest) => {
    setServerErrors({});

    try {
      await organizerApi.updateEvent(event.id, body);
      toast.success('Event details saved.');
      reload();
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
        <p className="text-sm text-muted-foreground">Update the core information attendees see.</p>
      </div>
      <EventForm key={event.updatedAt} initial={event} submitLabel="Save changes" onSubmit={save} serverErrors={serverErrors} />
    </div>
  );
}
