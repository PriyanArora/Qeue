package io.github.priyanarora.qeue.identityservice.outbox;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface IdentityOutboxRepository extends JpaRepository<IdentityOutboxMessage, UUID> {
    List<IdentityOutboxMessage> findByStatusOrderBySeqAsc(OutboxStatus status, Limit limit);

    @Modifying
    @Transactional
    @Query("DELETE FROM IdentityOutboxMessage m "
            + "WHERE m.status = OutboxStatus.PUBLISHED AND m.publishedAt < :cutoff")
    int deletePublishedBefore(Instant cutoff);
}
