// Short names for the generated contract types. Run `npm run gen:api` after editing contracts/openapi.
import type { Event, Identity, Registration as Reg } from './api-types';

type IdentitySchemas = Identity.components['schemas'];
type EventSchemas = Event.components['schemas'];
type RegSchemas = Reg.components['schemas'];

// ----- Identity -----

export type User = IdentitySchemas['User'];
export type AuthResponse = IdentitySchemas['AuthResponse'];
export type Role = User['role'];

// ----- Events -----

export type EventSummary = EventSchemas['EventSummary'];
export type EventDetail = EventSchemas['EventDetail'];
export type EventRequest = EventSchemas['EventRequest'];
export type EventFormat = EventRequest['eventFormat'];
export type EventStatus = EventSummary['status'];

export type RegistrationQuestionRequest = EventSchemas['RegistrationQuestionRequest'];
export type RegistrationQuestion = EventSchemas['RegistrationQuestion'];
export type QuestionType = RegistrationQuestionRequest['questionType'];
export type RegistrationTypeRequest = EventSchemas['RegistrationTypeRequest'];
export type RegistrationType = EventSchemas['RegistrationType'];

export type SpeakerRequest = EventSchemas['SpeakerRequest'];
export type Speaker = EventSchemas['Speaker'];
export type SessionRequest = EventSchemas['SessionRequest'];
export type Session = EventSchemas['Session'];

export type SurveyRequest = EventSchemas['SurveyRequest'];
export type SurveyQuestionRequest = EventSchemas['SurveyQuestionRequest'];
export type Survey = EventSchemas['Survey'];
export type SurveyStatus = Survey['status'];

// ----- Registrations / tickets / check-in / analytics / survey answers -----

export type RegistrationRequest = RegSchemas['RegistrationRequest'];
export type RegistrationAnswer = RegSchemas['RegistrationAnswer'];
export type Registration = RegSchemas['Registration'];
export type OrganizerRegistration = RegSchemas['OrganizerRegistration'];
export type RegistrationStatus = Registration['status'];
export type CheckInStatus = Registration['checkInStatus'];
export type Ticket = RegSchemas['Ticket'];
export type CheckInResponse = RegSchemas['CheckInResponse'];
export type Analytics = RegSchemas['Analytics'];
export type SurveyAnswer = RegSchemas['SurveyAnswer'];
export type SurveySubmissionRequest = RegSchemas['SurveySubmissionRequest'];
export type SurveySubmission = RegSchemas['SurveySubmission'];

// Query params for the organizer attendee list.
export type RegistrationListParams = NonNullable<Reg.operations['listOrganizerRegistrations']['parameters']['query']>;
