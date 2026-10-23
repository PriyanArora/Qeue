package com.pm.eventservice.repository;

import com.pm.eventservice.model.EventOutboxMessage;
import com.pm.eventservice.model.OutboxStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EventOutboxRepository extends JpaRepository<EventOutboxMessage, UUID> {
    List<EventOutboxMessage> findTop100ByStatusOrderBySeqAsc(OutboxStatus status);

    Optional<EventOutboxMessage> findByAggregateIdAndEventType(UUID aggregateId, String eventType);
}
