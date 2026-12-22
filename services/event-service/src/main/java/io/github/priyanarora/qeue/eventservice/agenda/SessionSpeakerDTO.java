package io.github.priyanarora.qeue.eventservice.agenda;

import java.util.UUID;

/** A session names its speakers, and the speaker list holds their full profiles. */
record SessionSpeakerDTO(
        UUID id,
        String name
) {
}
