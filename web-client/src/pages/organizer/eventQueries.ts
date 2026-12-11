import { api } from '@/lib/api';

/** The organizer's event list. */
export const organizerEvents = api.queryOptions('get', '/api/organizer/events');

/** The queries of one organizer event; a key without query params also matches every filtered list. */
export function eventQueries(eventId: string) {
  const byEvent = { params: { path: { eventId } } };
  return {
    event: api.queryOptions('get', '/api/organizer/events/{eventId}', byEvent),
    types: api.queryOptions('get', '/api/organizer/events/{eventId}/registration-types', byEvent),
    questions: api.queryOptions('get', '/api/organizer/events/{eventId}/registration-questions', byEvent),
    speakers: api.queryOptions('get', '/api/organizer/events/{eventId}/speakers', byEvent),
    sessions: api.queryOptions('get', '/api/organizer/events/{eventId}/sessions', byEvent),
    surveys: api.queryOptions('get', '/api/organizer/events/{eventId}/surveys', byEvent),
    analytics: api.queryOptions('get', '/api/organizer/events/{eventId}/analytics', byEvent),
    registrations: api.queryOptions('get', '/api/organizer/events/{eventId}/registrations', byEvent),
  };
}
