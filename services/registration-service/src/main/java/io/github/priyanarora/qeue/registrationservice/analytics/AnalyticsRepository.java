package io.github.priyanarora.qeue.registrationservice.analytics;

import io.github.priyanarora.qeue.registrationservice.registration.CheckInStatus;
import io.github.priyanarora.qeue.registrationservice.registration.Registration;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationStatus;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface AnalyticsRepository extends Repository<Registration, UUID> {
    long countByEventIdAndStatus(UUID eventId, RegistrationStatus status);

    long countByEventIdAndStatusAndCheckInStatus(UUID eventId, RegistrationStatus status, CheckInStatus checkInStatus);

    @Query("""
            select new io.github.priyanarora.qeue.registrationservice.analytics.TypeCount(
                registration.registrationTypeNameSnapshot, count(registration))
            from Registration registration
            where registration.eventId = :eventId
              and registration.status =
                    io.github.priyanarora.qeue.registrationservice.registration.RegistrationStatus.CONFIRMED
              and registration.registrationTypeNameSnapshot is not null
            group by registration.registrationTypeNameSnapshot
            order by registration.registrationTypeNameSnapshot
            """)
    List<TypeCount> countConfirmedByType(@Param("eventId") UUID eventId);
}
