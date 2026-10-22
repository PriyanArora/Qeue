package com.pm.registrationservice.repository;

import com.pm.registrationservice.dto.RegistrationTypeBreakdownDTO;
import com.pm.registrationservice.model.CheckInStatus;
import com.pm.registrationservice.model.Registration;
import com.pm.registrationservice.model.RegistrationStatus;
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

    long countByEventIdAndStatus(UUID eventId, RegistrationStatus status);

    long countByEventIdAndCheckInStatus(UUID eventId, CheckInStatus checkInStatus);

    @Query("""
            select new com.pm.registrationservice.dto.RegistrationTypeBreakdownDTO(registration.registrationTypeNameSnapshot, count(registration))
            from Registration registration
            where registration.eventId = :eventId
              and registration.status = com.pm.registrationservice.model.RegistrationStatus.CONFIRMED
              and registration.registrationTypeNameSnapshot is not null
            group by registration.registrationTypeNameSnapshot
            order by registration.registrationTypeNameSnapshot
            """)
    List<RegistrationTypeBreakdownDTO> countConfirmedByType(@Param("eventId") UUID eventId);

    Optional<Registration> findByEventIdAndTicketCodeHash(UUID eventId, String ticketCodeHash);

    Optional<Registration> findFirstByEventIdAndAttendeeIdAndStatus(UUID eventId, UUID attendeeId, RegistrationStatus status);

    List<Registration> findByStatus(RegistrationStatus status);

    Optional<Registration> findByIdAndEventId(UUID id, UUID eventId);

    @Query("select registration.eventId from Registration registration where registration.id = :id")
    Optional<UUID> findEventIdById(@Param("id") UUID id);

    /** Writes only the hash columns and skips a row cancelled meanwhile, so the boot recompute never conflicts with a cancel. */
    @Modifying
    @Query("""
            update Registration registration
            set registration.ticketCodeHash = :ticketCodeHash,
                registration.ticketCodeIssuedAt = registration.createdAt
            where registration.id = :id
              and registration.status = com.pm.registrationservice.model.RegistrationStatus.CONFIRMED
            """)
    int updateTicketCodeHash(@Param("id") UUID id, @Param("ticketCodeHash") String ticketCodeHash);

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
