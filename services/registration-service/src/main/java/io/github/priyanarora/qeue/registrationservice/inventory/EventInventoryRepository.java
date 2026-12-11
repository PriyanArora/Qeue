package io.github.priyanarora.qeue.registrationservice.inventory;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface EventInventoryRepository extends JpaRepository<EventInventory, UUID> {
    /** Every write path takes this lock first, and the Postgres lock_timeout bounds the wait. */
    // ponytail: one registration at a time per event, use an atomic conditional count UPDATE past that
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select inventory from EventInventory inventory where inventory.eventId = :eventId")
    Optional<EventInventory> findByEventIdForUpdate(@Param("eventId") UUID eventId);
}
