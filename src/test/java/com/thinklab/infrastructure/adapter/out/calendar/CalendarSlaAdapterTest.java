package com.thinklab.infrastructure.adapter.out.calendar;

import com.thinklab.domain.model.SlaClock;
import com.thinklab.domain.model.SlaClock.Wait;
import com.thinklab.domain.port.WorkingTimePort.Deadlines;
import com.thinklab.infrastructure.adapter.out.calendar.CalendarSlaAdapter.DueDates;
import com.thinklab.kit.security.ServiceTokenProvider;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.MutableHttpRequest;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.exceptions.HttpClientException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class CalendarSlaAdapterTest {

    private static final Instant NINE = Instant.parse("2027-01-04T12:00:00Z");
    private static final Instant ELEVEN = NINE.plus(Duration.ofHours(2));
    private static final Wait WAIT = new Wait(NINE.plus(Duration.ofHours(1)), NINE.plus(Duration.ofHours(25)));
    private static final List<Duration> TARGETS = List.of(Duration.ofMinutes(30), Duration.ofDays(3));

    private final HttpClient client = mock(HttpClient.class);
    private final CalendarSlaAdapter adapter = new CalendarSlaAdapter(client, true);
    private final UUID organisation = UUID.randomUUID();
    private final UUID calendar = UUID.randomUUID();
    private final UUID asset = UUID.randomUUID();

    private String answers(Mono<DueDates> answer, Runnable question) {
        when(client.retrieve(any(HttpRequest.class), eq(DueDates.class))).thenReturn(answer);
        question.run();
        ArgumentCaptor<HttpRequest<Object>> asked = ArgumentCaptor.captor();
        verify(client).retrieve(asked.capture(), eq(DueDates.class));
        assertEquals(organisation.toString(), asked.getValue().getHeaders().get("X-Tenant-Id"));
        return asked.getValue().getUri().toString();
    }

    @Test
    @DisplayName("each target is asked, with the priority and the asset when there are, and the calendar used comes with the answer")
    void dueDates() {
        List<Instant> due = List.of(ELEVEN, ELEVEN.plusSeconds(1));
        String address = answers(Mono.just(new DueDates(calendar, due)),
                () -> assertEquals(new Deadlines(calendar, due), adapter.dueDates(organisation, NINE, TARGETS, "P2", asset).block()));

        assertEquals("/calendar-sla/v1/due-date/evaluate?from=2027-01-04T12%3A00%3A00Z&target=PT30M&target=PT72H&priority=P2&assetId=" + asset, address);
    }

    @Test
    @DisplayName("a calendar that does not answer leaves the deadlines on the clock of the wall")
    void dueDatesWithoutAnswer() {
        String address = answers(Mono.error(new HttpClientException("down")),
                () -> assertEquals(new Deadlines(null, List.of(NINE.plus(TARGETS.get(0)), NINE.plus(TARGETS.get(1)))), adapter.dueDates(organisation, NINE, TARGETS, null, null).block()));

        assertEquals("/calendar-sla/v1/due-date/evaluate?from=2027-01-04T12%3A00%3A00Z&target=PT30M&target=PT72H", address);
    }

    @Test
    @DisplayName("turned off, nothing is asked")
    void off() {
        assertNull(new CalendarSlaAdapter(client, false).dueDates(organisation, NINE, TARGETS, "P2", null).block());
        verifyNoInteractions(client);
    }

    @Test
    @DisplayName("after a wait, the calendar says where the deadline goes")
    void resumed() {
        Instant moved = ELEVEN.plus(Duration.ofDays(3));
        String address = answers(Mono.just(new DueDates(calendar, List.of(moved))), () -> assertEquals(moved, adapter.resumed(organisation, ELEVEN, WAIT, calendar).block()));

        assertEquals("/calendar-sla/v1/due-date/resumption/evaluate?dueAt=2027-01-04T14%3A00%3A00Z&pausedAt=2027-01-04T13%3A00%3A00Z&resumedAt=2027-01-05T13%3A00%3A00Z&calendarId=" + calendar, address);
    }

    @Test
    @DisplayName("without a calendar, or without an answer, a deadline moves by the time it waited; one that was late stays where it was, and nobody is asked")
    void resumedOnTheWall() {
        Instant aDayLater = ELEVEN.plus(Duration.ofDays(1));
        assertEquals(aDayLater, adapter.resumed(organisation, ELEVEN, WAIT, null).block());
        assertEquals(NINE, adapter.resumed(organisation, NINE, WAIT, calendar).block());
        verifyNoInteractions(client);

        when(client.retrieve(any(HttpRequest.class), eq(DueDates.class))).thenReturn(Mono.error(new HttpClientException("down")));
        assertEquals(aDayLater, adapter.resumed(organisation, ELEVEN, WAIT, calendar).block());
    }

    @Test
    @DisplayName("while it waits, a clock is judged at the moment it stopped, and each wait is kept")
    void clock() {
        SlaClock running = SlaClock.running(calendar);
        SlaClock paused = running.paused(WAIT.pausedAt());

        assertEquals(ELEVEN, running.judgedAt(ELEVEN));
        assertEquals(WAIT.pausedAt(), paused.judgedAt(ELEVEN));
        assertEquals(new SlaClock(calendar, null, List.of(WAIT)), paused.resumed(WAIT.resumedAt()));
    }

    @Test
    @DisplayName("the questions carry the token of this service")
    void token() {
        ServiceTokenProvider tokens = mock(ServiceTokenProvider.class);
        when(tokens.token()).thenReturn("abc");
        MutableHttpRequest<?> request = HttpRequest.GET("/");

        new CalendarTokenFilter(tokens).addServiceToken(request);

        assertEquals("Bearer abc", request.getHeaders().get("Authorization"));
    }
}
