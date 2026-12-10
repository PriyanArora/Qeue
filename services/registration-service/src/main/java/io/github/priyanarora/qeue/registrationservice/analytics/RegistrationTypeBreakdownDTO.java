package io.github.priyanarora.qeue.registrationservice.analytics;

public record RegistrationTypeBreakdownDTO(
        String registrationTypeName,
        long confirmedCount
) {
}
