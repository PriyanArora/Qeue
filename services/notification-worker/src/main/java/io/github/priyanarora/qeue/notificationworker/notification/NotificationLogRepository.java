package io.github.priyanarora.qeue.notificationworker.notification;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface NotificationLogRepository extends JpaRepository<NotificationLog, UUID> {
    Optional<NotificationLog> findByRegistrationIdAndNotificationType(
            UUID registrationId,
            NotificationType notificationType);

    @Modifying
    @Query("DELETE FROM NotificationLog l WHERE l.createdAt < :cutoff")
    int deleteCreatedBefore(Instant cutoff);
}
