import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { generatePath, useNavigate } from 'react-router';
import { toast } from 'sonner';
import { api, ApiError } from '@/lib/api';
import { organizerEvents } from '@/pages/organizer/eventQueries';
import type { EventRequest } from '@/lib/types';
import { Container, PageHeader } from '@/components/layout/Page';
import { EventForm } from '@/pages/organizer/EventForm';
import { PATHS } from '@/paths';

export function EventCreatePage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [serverErrors, setServerErrors] = useState<Record<string, string>>({});
  const createEvent = api.useMutation('post', '/api/organizer/events', {
    onSuccess: () => queryClient.invalidateQueries({ queryKey: organizerEvents.queryKey }),
  });

  const create = async (body: EventRequest) => {
    setServerErrors({});

    try {
      const created = await createEvent.mutateAsync({ body });
      toast.success('Event created as a draft.');
      void navigate(generatePath(PATHS.organizerEvent, { eventId: created.id }));
    } catch (err) {
      if (err instanceof ApiError) {
        toast.error(err.message);

        if (err.fields) {
          setServerErrors(err.fields);
        }
      } else {
        toast.error('Could not create the event.');
      }
    }
  };

  return (
    <Container size="md">
      <title>Create event | qeue</title>
      <PageHeader
        breadcrumbs={[{ label: 'Organizer', to: PATHS.organizer }, { label: 'New event' }]}
        title="Create an event"
        description="Start as a draft. You can add registration types, speakers, and an agenda before you publish."
      />
      <EventForm
        submitLabel="Create event"
        onSubmit={create}
        onCancel={() => void navigate(PATHS.organizer)}
        serverErrors={serverErrors}
      />
    </Container>
  );
}
