package io.github.priyanarora.qeue.registrationservice.registration;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RegistrationRepository extends JpaRepository<Registration, UUID> {
    boolean existsByEventIdAndAttendeeIdAndStatus(UUID eventId, UUID attendeeId, RegistrationStatus status);

    Optional<Registration> findByEventIdAndAttendeeIdAndStatus(UUID eventId, UUID attendeeId,
            RegistrationStatus status);

    Optional<Registration> findByAttendeeIdAndIdempotencyKey(UUID attendeeId, String idempotencyKey);

    List<Registration> findByAttendeeIdOrderByCreatedAtDesc(UUID attendeeId);

    List<Registration> findByEventIdOrderByCreatedAtDesc(UUID eventId);

    List<Registration> findByEventIdAndStatus(UUID eventId, RegistrationStatus status);

    /** A null status or type means "any". */
    @Query("""
            select registration from Registration registration
            where registration.eventId = :eventId
              and (:status is null or registration.status = :status)
              and (:registrationTypeId is null or registration.registrationTypeId = :registrationTypeId)
            """)
    List<Registration> findForOrganizer(@Param("eventId") UUID eventId,
                                        @Param("status") RegistrationStatus status,
                                        @Param("registrationTypeId") UUID registrationTypeId,
                                        Sort sort);

    Optional<Registration> findByEventIdAndTicketCodeHash(UUID eventId, String ticketCodeHash);

    Optional<Registration> findByIdAndEventId(UUID id, UUID eventId);

    @Query("select registration.eventId from Registration registration where registration.id = :id")
    Optional<UUID> findEventIdById(@Param("id") UUID id);

    /** Returns 1 for the first check-in and 0 for a repeat scan. */
    @Modifying(clearAutomatically = true)
    @Query("""
            update Registration registration
            set registration.checkInStatus =
                    io.github.priyanarora.qeue.registrationservice.registration.CheckInStatus.CHECKED_IN,
                registration.checkedInAt = :checkedInAt
            where registration.id = :id
              and registration.checkInStatus <>
                    io.github.priyanarora.qeue.registrationservice.registration.CheckInStatus.CHECKED_IN
            """)
    int markCheckedIn(@Param("id") UUID id, @Param("checkedInAt") Instant checkedInAt);
}
