package com.thinklab.infrastructure.adapter.out.persistence.entity;

import com.thinklab.domain.model.SlaClock;
import com.thinklab.domain.model.SlaClock.Wait;
import io.micronaut.core.annotation.Introspected;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** How MongoDB keeps the clock of the deadlines. A ticket from before the calendar has none. */
@Introspected
public record SlaClockDocument(UUID calendarId, Instant pausedAt, List<WaitDocument> waits) {

    public static SlaClockDocument fromDomain(SlaClock clock) {
        return clock == null ? null
                : new SlaClockDocument(clock.calendarId(), clock.pausedAt(), clock.waits().stream().map(wait -> new WaitDocument(wait.pausedAt(), wait.resumedAt())).toList());
    }

    static SlaClock toDomain(SlaClockDocument document) {
        return document == null ? null
                : new SlaClock(document.calendarId(), document.pausedAt(), document.waits().stream().map(wait -> new Wait(wait.pausedAt(), wait.resumedAt())).toList());
    }

    @Introspected
    public record WaitDocument(Instant pausedAt, Instant resumedAt) {
    }
}
