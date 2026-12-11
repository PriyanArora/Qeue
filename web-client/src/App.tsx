import { lazy } from 'react';
import { Routes, Route, Navigate } from 'react-router';
import { AppLayout } from '@/components/layout/AppLayout';
import { RequireAuth } from '@/components/layout/RequireAuth';
import { LandingPage } from '@/pages/LandingPage';
import { BrowseEventsPage } from '@/pages/events/BrowseEventsPage';
import { LoginPage } from '@/pages/auth/LoginPage';
import { SignupPage } from '@/pages/auth/SignupPage';
import { EventCreatePage } from '@/pages/organizer/EventCreatePage';
import { OrganizerDashboardPage } from '@/pages/organizer/OrganizerDashboardPage';
import { OverviewTab } from '@/pages/organizer/tabs/OverviewTab';
import { EventEditTab } from '@/pages/organizer/tabs/EventEditTab';
import { CheckInTab } from '@/pages/organizer/tabs/CheckInTab';
import { AnalyticsTab } from '@/pages/organizer/tabs/AnalyticsTab';
import { ForbiddenPage, NotFoundPage } from '@/pages/StatusPages';

const EventDetailPage = lazy(() => import('@/pages/events/EventDetailPage').then((m) => ({ default: m.EventDetailPage })));
const EventRegisterPage = lazy(() => import('@/pages/events/EventRegisterPage').then((m) => ({ default: m.EventRegisterPage })));
const EventSurveyPage = lazy(() => import('@/pages/events/EventSurveyPage').then((m) => ({ default: m.EventSurveyPage })));

const MyRegistrationsPage = lazy(() => import('@/pages/attendee/MyRegistrationsPage').then((m) => ({ default: m.MyRegistrationsPage })));

const EventManageLayout = lazy(() => import('@/pages/organizer/EventManageLayout').then((m) => ({ default: m.EventManageLayout })));
const RegistrationTab = lazy(() => import('@/pages/organizer/tabs/registration/RegistrationTab').then((m) => ({ default: m.RegistrationTab })));
const AgendaTab = lazy(() => import('@/pages/organizer/tabs/agenda/AgendaTab').then((m) => ({ default: m.AgendaTab })));
const AttendeesTab = lazy(() => import('@/pages/organizer/tabs/AttendeesTab').then((m) => ({ default: m.AttendeesTab })));
const SurveysTab = lazy(() => import('@/pages/organizer/tabs/SurveysTab').then((m) => ({ default: m.SurveysTab })));

export function App() {
  return (
    <Routes>
      {/* Auth screens use their own full-bleed layout */}
      <Route path="/login" element={<LoginPage />} />
      <Route path="/signup" element={<SignupPage />} />

      {/* Everything else shares the site header/footer chrome */}
      <Route element={<AppLayout />}>
        <Route index element={<LandingPage />} />
        <Route path="events" element={<BrowseEventsPage />} />
        <Route path="events/:eventId" element={<EventDetailPage />} />
        <Route path="events/:eventId/survey" element={<EventSurveyPage />} />
        <Route path="forbidden" element={<ForbiddenPage />} />

        {/* Attendee-only */}
        <Route element={<RequireAuth role="ATTENDEE" />}>
          <Route path="events/:eventId/register" element={<EventRegisterPage />} />
          <Route path="my/registrations" element={<MyRegistrationsPage />} />
        </Route>

        {/* Organizer-only */}
        <Route element={<RequireAuth role="ORGANIZER" />}>
          <Route path="organizer" element={<OrganizerDashboardPage />} />
          <Route path="organizer/events/new" element={<EventCreatePage />} />
          <Route path="organizer/events/:eventId" element={<EventManageLayout />}>
            <Route index element={<OverviewTab />} />
            <Route path="details" element={<EventEditTab />} />
            <Route path="registration" element={<RegistrationTab />} />
            <Route path="agenda" element={<AgendaTab />} />
            <Route path="attendees" element={<AttendeesTab />} />
            <Route path="check-in" element={<CheckInTab />} />
            <Route path="analytics" element={<AnalyticsTab />} />
            <Route path="surveys" element={<SurveysTab />} />
          </Route>
        </Route>

        <Route path="404" element={<NotFoundPage />} />
        <Route path="*" element={<Navigate to="/404" replace />} />
      </Route>
    </Routes>
  );
}
