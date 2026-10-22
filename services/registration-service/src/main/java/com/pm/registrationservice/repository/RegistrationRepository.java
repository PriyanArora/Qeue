package com.pm.registrationservice.repository;

import com.pm.registrationservice.model.Registration;
import com.pm.registrationservice.model.RegistrationStatus;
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

    Optional<Registration> findByAttendeeIdAndIdempotencyKey(UUID attendeeId, String idempotencyKey);

    List<Registration> findByAttendeeIdOrderByCreatedAtDesc(UUID attendeeId);

    List<Registration> findByEventIdOrderByCreatedAtDesc(UUID eventId);

    Optional<Registration> findByEventIdAndTicketCodeHash(UUID eventId, String ticketCodeHash);

    Optional<Registration> findFirstByEventIdAndAttendeeIdAndStatus(UUID eventId, UUID attendeeId, RegistrationStatus status);

    List<Registration> findByStatus(RegistrationStatus status);

    Optional<Registration> findByIdAndEventId(UUID id, UUID eventId);

    @Query("select registration.eventId from Registration registration where registration.id = :id")
    Optional<UUID> findEventIdById(@Param("id") UUID id);

    /** Returns 1 for the first check-in and 0 for a repeat scan (TIX-9). */
    @Modifying(clearAutomatically = true)
    @Query("""
            update Registration registration
            set registration.checkInStatus = com.pm.registrationservice.model.CheckInStatus.CHECKED_IN,
                registration.checkedInAt = :checkedInAt,
                registration.checkedInByOrganizerId = :organizerId
            where registration.id = :id
              and registration.checkInStatus <> com.pm.registrationservice.model.CheckInStatus.CHECKED_IN
            """)
    int markCheckedIn(@Param("id") UUID id, @Param("organizerId") UUID organizerId, @Param("checkedInAt") Instant checkedInAt);
}
