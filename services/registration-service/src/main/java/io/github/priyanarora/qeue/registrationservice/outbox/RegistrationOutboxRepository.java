package io.github.priyanarora.qeue.registrationservice.outbox;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RegistrationOutboxRepository extends JpaRepository<RegistrationOutboxMessage, UUID> {
    List<RegistrationOutboxMessage> findByStatusOrderBySeqAsc(OutboxStatus status, Limit limit);
}
