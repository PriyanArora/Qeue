package com.pm.registrationservice.service;

import com.pm.registrationservice.model.Registration;
import com.pm.registrationservice.model.RegistrationStatus;
import com.pm.registrationservice.repository.RegistrationRepository;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class TicketHashRecomputer {
    private final RegistrationRepository registrationRepository;
    private final TicketCodes ticketCodes;

    public TicketHashRecomputer(RegistrationRepository registrationRepository, TicketCodes ticketCodes) {
        this.registrationRepository = registrationRepository;
        this.ticketCodes = ticketCodes;
    }

    /** Recomputes every confirmed ticket hash, covering rows from before derived codes and a changed secret. */
    // ponytail: reads all CONFIRMED rows at each boot; move to a one-off job once that gets slow.
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void recomputeTicketHashes() {
        for (Registration registration : registrationRepository.findByStatus(RegistrationStatus.CONFIRMED)) {
            String hash = ticketCodes.hash(ticketCodes.codeFor(registration.getId()));
            if (!hash.equals(registration.getTicketCodeHash())) {
                registrationRepository.updateTicketCodeHash(registration.getId(), hash);
            }
        }
    }
}
