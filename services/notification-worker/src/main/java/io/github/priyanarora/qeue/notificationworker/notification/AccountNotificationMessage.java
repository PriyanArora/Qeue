package io.github.priyanarora.qeue.notificationworker.notification;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** The payload of every identity-service message, checked once by notification-worker before it is used. */
public record AccountNotificationMessage(
        @NotNull AccountMessage eventType,
        @NotNull UUID tokenId,
        @NotBlank String email,
        @NotBlank @Size(max = 128) String token
) {
}
