package com.thinklab.application.usecase;

import com.thinklab.domain.model.Incident;
import com.thinklab.domain.model.SlaClock;
import com.thinklab.domain.model.SlaClock.Wait;
import com.thinklab.domain.port.WorkingTimePort;
import jakarta.inject.Singleton;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The deadlines of an incident in the working time of the company (ADR-035). The place of the first asset it affects says which calendar counts. With the
 * calendar turned off it changes nothing: the deadlines run on the clock of the wall, as the aggregate works them out by itself.
 */
@Singleton
public class IncidentDeadlines {

    private final WorkingTimePort workingTime;
    private final IncidentSlaProperties targets;

    public IncidentDeadlines(WorkingTimePort workingTime, IncidentSlaProperties targets) {
        this.workingTime = workingTime;
        this.targets = targets;
    }

    /** For one just opened, or whose priority changed: both targets count again from the moment it was opened, and each wait it had counts again too. */
    Mono<Incident> start(Incident incident) {
        UUID asset = incident.getAffectedAssetIds().stream().findFirst().orElse(null);
        var target = targets.targetsFor(incident.getPriority());
        return workingTime.dueDates(incident.getOrganisationId(), incident.getCreatedAt(), List.of(target.response(), target.resolution()), incident.getPriority().name(), asset)
                .flatMap(given -> {
                    SlaClock before = incident.getSlaClock() == null ? SlaClock.running(null) : incident.getSlaClock();
                    SlaClock clock = new SlaClock(given.calendarId(), before.pausedAt(), before.waits());
                    Mono<Instant> resolution = Mono.just(given.dueAt().get(1));
                    for (Wait wait : clock.waits()) {
                        resolution = resolution.flatMap(at -> moved(incident, at, wait, clock.calendarId()));
                    }
                    return resolution.doOnNext(resolutionDueAt -> incident.runBy(clock, given.dueAt().get(0), resolutionDueAt));
                })
                .thenReturn(incident);
    }

    /** For one that was just resumed: what was left of the resolution target when it stopped is what is left now. */
    Mono<Incident> resume(Incident incident) {
        SlaClock clock = incident.getSlaClock();
        return clock == null ? Mono.just(incident)
                : moved(incident, incident.getResolutionDueAt(), clock.waits().getLast(), clock.calendarId()).doOnNext(incident::moveResolutionDueAt).thenReturn(incident);
    }

    private Mono<Instant> moved(Incident incident, Instant dueAt, Wait wait, UUID calendarId) {
        return workingTime.resumed(incident.getOrganisationId(), dueAt, wait, calendarId);
    }
}
