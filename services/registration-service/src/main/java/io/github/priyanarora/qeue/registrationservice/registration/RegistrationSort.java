package io.github.priyanarora.qeue.registrationservice.registration;

import org.springframework.data.domain.Sort;

import static org.springframework.data.domain.Sort.Order.asc;
import static org.springframework.data.domain.Sort.Order.desc;

/** Sort orders for the organizer registration list. Constant names are the API's `sort` values. */
public enum RegistrationSort {
    createdAtAsc(Sort.by(asc("createdAt"))),
    createdAtDesc(Sort.by(desc("createdAt"))),
    emailAsc(Sort.by(asc("attendeeEmail").ignoreCase())),
    emailDesc(Sort.by(desc("attendeeEmail").ignoreCase())),
    statusAsc(Sort.by(asc("status"))),
    statusDesc(Sort.by(desc("status")));

    private final Sort sort;

    RegistrationSort(Sort sort) {
        this.sort = sort;
    }

    public Sort sort() {
        return sort;
    }
}
