import { hasStarted } from '@/lib/datetime';
import type { EventDetail } from '@/lib/types';

type EventState = Pick<EventDetail, 'status' | 'startsAt'>;

/** What the server allows on an event right now, so the UI never offers a write it would refuse. */
export function eventPermissions(event: EventState) {
  const draft = event.status === 'DRAFT';
  const published = event.status === 'PUBLISHED';
  const cancelled = event.status === 'CANCELLED';
  const notStarted = !hasStarted(event.startsAt);

  return {
    canEditDetailsAndSetup: draft,
    canPublish: draft && notStarted,
    canCancel: !cancelled,
    canEditAgendaAndSurveys: !cancelled,
    canViewPublicPage: published,
    cancelled,
    registrationOpen: published && notStarted,
  };
}
