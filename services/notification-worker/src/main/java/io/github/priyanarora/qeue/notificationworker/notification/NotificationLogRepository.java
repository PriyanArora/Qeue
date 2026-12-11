package io.github.priyanarora.qeue.notificationworker.notification;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface NotificationLogRepository extends JpaRepository<NotificationLog, UUID> {
    Optional<NotificationLog> findByRegistrationIdAndNotificationType(
            UUID registrationId,
            NotificationType notificationType);
}
