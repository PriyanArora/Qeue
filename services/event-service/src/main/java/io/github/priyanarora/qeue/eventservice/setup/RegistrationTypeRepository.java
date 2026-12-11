package io.github.priyanarora.qeue.eventservice.setup;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RegistrationTypeRepository extends JpaRepository<RegistrationType, UUID> {
    List<RegistrationType> findByEventIdOrderBySortOrderAsc(UUID eventId);

    List<RegistrationType> findByEventIdAndActiveTrueOrderBySortOrderAsc(UUID eventId);

    long countByEventId(UUID eventId);

    Optional<RegistrationType> findByIdAndEventId(UUID id, UUID eventId);
}
