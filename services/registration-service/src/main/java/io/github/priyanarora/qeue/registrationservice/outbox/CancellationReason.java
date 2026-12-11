package io.github.priyanarora.qeue.registrationservice.outbox;

/** Why a registration was cancelled: by its attendee, or by the event-cancel cascade. */
public enum CancellationReason {
    ATTENDEE,
    EVENT_CANCELLED
}
