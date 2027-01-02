package com.thinklab.domain.port;

import com.thinklab.domain.model.SlaClock.Wait;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** When a target falls due in the working time of the company, as the calendar service says. */
public interface WorkingTimePort {

    /**
     * Empty when the calendar is turned off: the deadlines then run on the clock of the wall and never stop. A calendar that does not answer never stops
     * a ticket: the clock of the wall counts, and the log says so.
     *
     * @param priority P1 to P4, or none when the ticket has no priority
     * @param assetId  the asset it is about, whose place says which calendar counts, or none
     */
    Mono<Deadlines> dueDates(UUID organisationId, Instant from, List<Duration> targets, String priority, UUID assetId);

    /** What a deadline becomes after a wait: what was left of it then is what is left of it now. One that was already late stays where it was. */
    Mono<Instant> resumed(UUID organisationId, Instant dueAt, Wait wait, UUID calendarId);

    /** @param dueAt one for each target, in the same order */
    record Deadlines(UUID calendarId, List<Instant> dueAt) {
    }
}
