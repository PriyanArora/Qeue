package io.github.priyanarora.qeue.eventservice.outbox;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface EventOutboxRepository extends JpaRepository<EventOutboxMessage, UUID> {
    List<EventOutboxMessage> findByStatusOrderBySeqAsc(OutboxStatus status, Limit limit);
}
