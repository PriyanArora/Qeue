package io.github.priyanarora.qeue.registrationservice.registration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.springframework.http.HttpStatus.NOT_FOUND;

/** Loads a registration and checks the attendee owns it, for every attendee read or write. */
@Component
public class RegistrationAccess {
    private static final Logger log = LoggerFactory.getLogger(RegistrationAccess.class);

    private final RegistrationRepository registrationRepository;

    RegistrationAccess(RegistrationRepository registrationRepository) {
        this.registrationRepository = registrationRepository;
    }

    public Registration findOwned(UUID registrationId, UUID attendeeId) {
        Registration registration = registrationRepository.findById(registrationId)
                .orElseThrow(RegistrationAccess::registrationNotFound);

        // Another attendee's registration looks missing, so its id reveals nothing
        if (!registration.getAttendeeId().equals(attendeeId)) {
            log.warn("Registration of another attendee action=ownership_denied userId={} registrationId={}",
                    attendeeId, registrationId);
            throw registrationNotFound();
        }

        return registration;
    }

    private static ResponseStatusException registrationNotFound() {
        return new ResponseStatusException(NOT_FOUND, "Registration not found");
    }
}
