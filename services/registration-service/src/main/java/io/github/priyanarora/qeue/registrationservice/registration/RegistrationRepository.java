package io.github.priyanarora.qeue.registrationservice.registration;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RegistrationRepository extends JpaRepository<Registration, UUID> {
    // The id breaks ties so no row repeats or drops between pages
    Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

    boolean existsByEventIdAndAttendeeIdAndStatus(UUID eventId, UUID attendeeId, RegistrationStatus status);

    Optional<Registration> findByEventIdAndAttendeeIdAndStatus(UUID eventId, UUID attendeeId,
            RegistrationStatus status);

    Optional<Registration> findByAttendeeIdAndIdempotencyKey(UUID attendeeId, String idempotencyKey);

    Page<Registration> findByAttendeeId(UUID attendeeId, Pageable page);

    List<Registration> findByEventIdOrderByCreatedAtDesc(UUID eventId);

    List<Registration> findByEventIdAndStatus(UUID eventId, RegistrationStatus status);

    /** A null status or type means "any", and the lowercase query matches literally, an empty one matches all. */
    @Query("""
            select registration from Registration registration
            where registration.eventId = :eventId
              and (:status is null or registration.status = :status)
              and (:registrationTypeId is null or registration.registrationTypeId = :registrationTypeId)
              and (locate(:query, lower(registration.attendeeEmail)) > 0
                or locate(:query, lower(registration.attendeeDisplayNameSnapshot)) > 0)
            """)
    Page<Registration> findForOrganizer(@Param("eventId") UUID eventId,
                                        @Param("status") RegistrationStatus status,
                                        @Param("registrationTypeId") UUID registrationTypeId,
                                        @Param("query") String query,
                                        Pageable page);

    Optional<Registration> findByEventIdAndTicketCodeHash(UUID eventId, String ticketCodeHash);

    Optional<Registration> findByIdAndEventId(UUID id, UUID eventId);

    @Query("select registration.eventId from Registration registration where registration.id = :id")
    Optional<UUID> findEventIdById(@Param("id") UUID id);
}
