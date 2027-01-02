package com.thinklab.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * What the deadlines of one ticket run by, and when they stood still. It is stored with the ticket, so a change of the calendar never moves a deadline
 * that was already given. A ticket from before there was a calendar has none, and its deadlines never stop.
 *
 * @param calendarId the calendar the deadlines were worked out with, or none when they run day and night
 * @param pausedAt   since when the ticket waits for something that is not of who works on it, or none while the clock runs
 * @param waits      the waits that are over, in order
 */
public record SlaClock(UUID calendarId, Instant pausedAt, List<Wait> waits) {

    public SlaClock {
        waits = List.copyOf(waits);
    }

    public static SlaClock running(UUID calendarId) {
        return new SlaClock(calendarId, null, List.of());
    }

    public SlaClock paused(Instant at) {
        return new SlaClock(calendarId, at, waits);
    }

    public SlaClock resumed(Instant at) {
        return new SlaClock(calendarId, null, Stream.concat(waits.stream(), Stream.of(new Wait(pausedAt, at))).toList());
    }

    /** The moment a target that is still running is judged at: while it waits, it is as late as it was when it stopped. */
    public Instant judgedAt(Instant now) {
        return pausedAt == null ? now : pausedAt;
    }

    public record Wait(Instant pausedAt, Instant resumedAt) {
        public Wait {
            Objects.requireNonNull(pausedAt, "pausedAt");
            Objects.requireNonNull(resumedAt, "resumedAt");
        }
    }
}
