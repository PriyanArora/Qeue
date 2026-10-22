package com.pm.registrationservice.service;

import com.pm.registrationservice.model.Registration;

import java.util.Comparator;

/** Sort orders for the organizer registration list. Constant names are the API's `sort` values. */
public enum RegistrationSort {
    createdAtAsc(Comparator.comparing(Registration::getCreatedAt)),
    createdAtDesc(Comparator.comparing(Registration::getCreatedAt).reversed()),
    emailAsc(Comparator.comparing(Registration::getAttendeeEmail, String.CASE_INSENSITIVE_ORDER)),
    emailDesc(Comparator.comparing(Registration::getAttendeeEmail, String.CASE_INSENSITIVE_ORDER).reversed()),
    statusAsc(Comparator.comparing((Registration registration) -> registration.getStatus().name())),
    statusDesc(Comparator.comparing((Registration registration) -> registration.getStatus().name()).reversed());

    private final Comparator<Registration> comparator;

    RegistrationSort(Comparator<Registration> comparator) {
        this.comparator = comparator;
    }

    public Comparator<Registration> comparator() {
        return comparator;
    }
}
