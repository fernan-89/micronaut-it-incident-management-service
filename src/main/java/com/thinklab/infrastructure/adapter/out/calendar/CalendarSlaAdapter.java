package com.thinklab.infrastructure.adapter.out.calendar;

import com.thinklab.domain.model.SlaClock.Wait;
import com.thinklab.domain.port.WorkingTimePort;
import io.micronaut.context.annotation.Property;
import io.micronaut.core.annotation.Nullable;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.http.uri.UriBuilder;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Asks {@code calendar-sla-service}, when {@code thinklab.calendar.enabled} is on. */
@Singleton
public class CalendarSlaAdapter implements WorkingTimePort {

    private static final Logger log = LoggerFactory.getLogger(CalendarSlaAdapter.class);

    private final HttpClient client;
    private final boolean enabled;

    public CalendarSlaAdapter(@Client("calendar-sla-service") HttpClient client, @Property(name = "thinklab.calendar.enabled", defaultValue = "false") boolean enabled) {
        this.client = client;
        this.enabled = enabled;
    }

    @Override
    public Mono<Deadlines> dueDates(UUID organisationId, Instant from, List<Duration> targets, String priority, UUID assetId) {
        if (!enabled) {
            return Mono.empty();
        }
        UriBuilder address = UriBuilder.of("/calendar-sla/v1/due-date/evaluate").queryParam("from", from).queryParam("target", targets.toArray());
        if (priority != null) {
            address.queryParam("priority", priority);
        }
        if (assetId != null) {
            address.queryParam("assetId", assetId);
        }
        return ask(organisationId, address).map(answer -> new Deadlines(answer.calendarId(), answer.dueAt()))
                .onErrorResume(failure -> {
                    log.warn("[INTEGRATION] The calendar did not answer, the deadlines run on the clock of the wall: {}", failure.getMessage());
                    return Mono.just(new Deadlines(null, targets.stream().map(from::plus).toList()));
                });
    }

    @Override
    public Mono<Instant> resumed(UUID organisationId, Instant dueAt, Wait wait, UUID calendarId) {
        if (calendarId == null || !dueAt.isAfter(wait.pausedAt())) {
            return Mono.just(onTheWall(dueAt, wait));
        }
        UriBuilder address = UriBuilder.of("/calendar-sla/v1/due-date/resumption/evaluate").queryParam("dueAt", dueAt)
                .queryParam("pausedAt", wait.pausedAt()).queryParam("resumedAt", wait.resumedAt()).queryParam("calendarId", calendarId);
        return ask(organisationId, address).map(answer -> answer.dueAt().getFirst())
                .onErrorResume(failure -> {
                    log.warn("[INTEGRATION] The calendar did not answer, the deadline moves by the time it waited: {}", failure.getMessage());
                    return Mono.just(onTheWall(dueAt, wait));
                });
    }

    private Mono<DueDates> ask(UUID organisationId, UriBuilder address) {
        return Mono.from(client.retrieve(HttpRequest.GET(address.build()).header("X-Tenant-Id", organisationId.toString()), DueDates.class));
    }

    private static Instant onTheWall(Instant dueAt, Wait wait) {
        return dueAt.isAfter(wait.pausedAt()) ? dueAt.plus(Duration.between(wait.pausedAt(), wait.resumedAt())) : dueAt;
    }

    @Serdeable
    record DueDates(@Nullable UUID calendarId, List<Instant> dueAt) {
    }
}
