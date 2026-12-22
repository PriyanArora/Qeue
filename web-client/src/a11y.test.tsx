import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import axe from 'axe-core';
import { describe, expect, it } from 'vitest';
import type { Analytics, Registration, RegistrationQuestion, RegistrationType, Session, Speaker, Survey, User } from '@/lib/types';
import { attendee, event, organizer, pageOf, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const PUBLIC = `/api/events/${event.id}`;
const ORGANIZER = `/api/organizer/events/${event.id}`;
const PAST = '2020-06-20T13:00:00Z';
const pastEvent = { ...event, startsAt: PAST, endsAt: '2020-06-20T21:00:00Z' };

const generalType: RegistrationType = {
  id: 't1',
  eventId: event.id,
  name: 'General',
  description: 'Standard admission',
  capacity: 50,
  active: true,
  sortOrder: 0,
};
const guestQuestion: RegistrationQuestion = {
  id: 'q1',
  eventId: event.id,
  questionText: 'Bringing a guest?',
  questionType: 'YES_NO',
  required: true,
  sortOrder: 0,
  active: true,
};
const speaker: Speaker = { id: 'sp1', eventId: event.id, name: 'Grace Hopper', title: 'Admiral', organization: 'Navy', bio: 'Compilers.' };
const session: Session = {
  id: 's1',
  eventId: event.id,
  title: 'Opening talk',
  description: 'Welcome.',
  startsAt: event.startsAt,
  endsAt: event.endsAt,
  roomName: 'Hall A',
  capacity: 50,
  status: 'PUBLISHED',
  speakers: [{ id: speaker.id, name: speaker.name }],
};
const survey: Survey = {
  id: 'sv1',
  eventId: event.id,
  title: 'Feedback',
  questions: [{ id: 'sq1', surveyId: 'sv1', questionText: 'Rate the event', questionType: 'RATING_1_TO_5', required: true, sortOrder: 0 }],
};
const registration: Registration = {
  registrationId: 'r1',
  eventId: event.id,
  eventTitle: event.title,
  startsAt: PAST,
  timezone: event.timezone,
  attendeeId: attendee.userId,
  attendeeEmail: attendee.email,
  attendeeDisplayNameSnapshot: attendee.displayName,
  status: 'CONFIRMED',
  checkInStatus: 'NOT_CHECKED_IN',
  createdAt: '2026-01-01T00:00:00Z',
  answers: [],
};
const analytics: Analytics = {
  capacity: 100,
  confirmedRegistrations: 1,
  cancelledRegistrations: 0,
  availableSeats: 99,
  checkIns: 0,
  noShows: 1,
  registrationTypeBreakdown: [{ registrationTypeName: 'General', confirmedCount: 1 }],
};
const submission = {
  submissionId: 'sub1',
  surveyId: survey.id,
  eventId: event.id,
  attendeeId: attendee.userId,
  submittedAt: '2026-01-02T00:00:00Z',
  answers: [{ questionId: 'sq1', answerText: null, ratingValue: 4 }],
};

/** Every GET the pages make, each list holding one item so list roles show. */
function mockEveryRead() {
  mockApi({
    'GET /api/events?size=6': () => ({ body: pageOf([event]) }),
    'GET /api/events?page=0': () => ({ body: pageOf([event]) }),
    [`GET ${PUBLIC}`]: () => ({ body: event }),
    [`GET ${PUBLIC}/speakers`]: () => ({ body: [speaker] }),
    [`GET ${PUBLIC}/sessions`]: () => ({ body: [session] }),
    [`GET ${PUBLIC}/registration-types`]: () => ({ body: [generalType] }),
    [`GET ${PUBLIC}/registration-questions`]: () => ({ body: [guestQuestion] }),
    [`GET ${PUBLIC}/availability`]: () => ({ body: { availableSeats: 10, registrationTypes: [{ registrationTypeId: generalType.id, availableSeats: 10 }] } }),
    [`GET ${PUBLIC}/surveys/active`]: () => ({ body: survey }),
    [`GET /api/me/events/${event.id}/registration`]: () => ({ body: { registrationId: null } }),
    'GET /api/me/registrations?page=0': () => ({ body: pageOf([registration]) }),
    'GET /api/me/registrations/r1/ticket': () => ({ body: { registrationId: 'r1', eventId: event.id, ticketCode: 'QEUE-1234', issuedAt: '2026-01-01T00:00:00Z' } }),
    'GET /api/organizer/events?size=100&page=0': () => ({ body: pageOf([pastEvent]) }),
    [`GET ${ORGANIZER}`]: () => ({ body: { ...event, status: 'DRAFT' } }),
    [`GET ${ORGANIZER}/registration-types`]: () => ({ body: [generalType] }),
    [`GET ${ORGANIZER}/registration-questions`]: () => ({ body: [guestQuestion] }),
    [`GET ${ORGANIZER}/speakers`]: () => ({ body: [speaker] }),
    [`GET ${ORGANIZER}/sessions`]: () => ({ body: [session] }),
    [`GET ${ORGANIZER}/surveys`]: () => ({ body: [survey] }),
    [`GET ${ORGANIZER}/analytics`]: () => ({ body: analytics }),
    [`GET ${ORGANIZER}/registrations?page=0`]: () => ({ body: pageOf([registration]) }),
    [`GET ${ORGANIZER}/surveys/${survey.id}/responses?page=0`]: () => ({ body: pageOf([submission]) }),
  });
}

interface PageCase {
  path: string;
  user?: User;
  ready: string;
}

const MANAGE = `/organizer/events/${event.id}`;

const PAGES: PageCase[] = [
  { path: '/', ready: 'Browse events' },
  { path: '/login', ready: 'Sign in' },
  { path: '/signup', ready: 'Create account' },
  { path: '/check-email', ready: 'Resend the link' },
  { path: '/verify#token=link-token', ready: 'Confirm my email' },
  { path: '/forgot-password', ready: 'Send reset link' },
  { path: '/reset#token=link-token', ready: 'Set new password' },
  { path: '/account/password', user: attendee, ready: 'Current password' },
  { path: '/events', ready: '1 event' },
  { path: `/events/${event.id}`, user: attendee, ready: 'Opening talk' },
  { path: `/events/${event.id}/register`, user: attendee, ready: 'Bringing a guest?' },
  { path: `/events/${event.id}/survey`, user: attendee, ready: 'Rate the event' },
  { path: '/my/registrations', user: attendee, ready: 'Spring Summit' },
  { path: '/forbidden', ready: "You don't have access" },
  { path: '/organizer', user: organizer, ready: 'Spring Summit' },
  { path: '/organizer/events/new', user: organizer, ready: 'Event title' },
  { path: MANAGE, user: organizer, ready: 'Setup checklist' },
  { path: `${MANAGE}/details`, user: organizer, ready: 'Event title' },
  { path: `${MANAGE}/registration`, user: organizer, ready: 'Bringing a guest?' },
  { path: `${MANAGE}/agenda`, user: organizer, ready: 'Opening talk' },
  { path: `${MANAGE}/attendees`, user: organizer, ready: attendee.email },
  { path: `${MANAGE}/check-in`, user: organizer, ready: 'Recent activity' },
  { path: `${MANAGE}/analytics`, user: organizer, ready: 'General' },
  { path: `${MANAGE}/surveys`, user: organizer, ready: 'Feedback' },
  { path: '/no-such-page', ready: 'Page not found' },
];

interface OverlayCase {
  overlay: string;
  path: string;
  user: User;
  open: string;
}

const OVERLAYS: OverlayCase[] = [
  { overlay: 'registration type', path: `${MANAGE}/registration`, user: organizer, open: 'Add type' },
  { overlay: 'question', path: `${MANAGE}/registration`, user: organizer, open: 'Add question' },
  { overlay: 'speaker', path: `${MANAGE}/agenda`, user: organizer, open: 'Add speaker' },
  { overlay: 'session', path: `${MANAGE}/agenda`, user: organizer, open: 'Add session' },
  { overlay: 'survey', path: `${MANAGE}/surveys`, user: organizer, open: 'Create survey' },
  { overlay: 'survey submissions', path: `${MANAGE}/surveys`, user: organizer, open: 'View submissions' },
  { overlay: 'ticket', path: '/my/registrations', user: attendee, open: 'Ticket' },
];

async function violations() {
  const results = await axe.run(document.body);
  return results.violations.map(({ id, nodes }) => ({ id, targets: nodes.map((node) => node.target.join(' ')) }));
}

describe('accessibility', () => {
  it.each(PAGES)('everyPagePassesAxe $path (WEB15)', async ({ path, user, ready }) => {
    mockEveryRead();
    renderApp(path, user);

    expect((await screen.findAllByText(ready)).length).toBeGreaterThan(0);
    expect(await violations()).toEqual([]);
  });

  it.each(OVERLAYS)('everyPagePassesAxe $overlay dialog (WEB15)', async ({ path, user, open }) => {
    mockEveryRead();
    const clicker = userEvent.setup();
    renderApp(path, user);

    await clicker.click(await screen.findByRole('button', { name: open }));
    await screen.findByRole('dialog');

    expect(await violations()).toEqual([]);
  });
});
