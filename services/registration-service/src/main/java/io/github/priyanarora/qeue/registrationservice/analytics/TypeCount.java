package io.github.priyanarora.qeue.registrationservice.analytics;

/** Confirmed registrations of one registration type. */
public record TypeCount(String registrationTypeName, long confirmedCount) {
}
