package com.thinklab.application.usecase;

import com.thinklab.application.dto.request.UpdateIncidentRequest;
import com.thinklab.application.dto.response.SlaResponse;
import com.thinklab.application.mapper.IncidentMapper;
import com.thinklab.application.usecase.ControlIncidentUseCase.Action;
import com.thinklab.domain.model.Incident;
import com.thinklab.domain.model.Incident.Impact;
import com.thinklab.domain.model.Incident.Priority;
import com.thinklab.domain.model.Incident.Urgency;
import com.thinklab.domain.model.SlaClock;
import com.thinklab.domain.model.SlaClock.Wait;
import com.thinklab.domain.port.WorkingTimePort;
import com.thinklab.domain.port.WorkingTimePort.Deadlines;
import com.thinklab.domain.repository.IncidentRepository;
import com.thinklab.infrastructure.adapter.out.persistence.entity.IncidentDocument.IncidentPersistenceMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The deadlines in the working time of the company (ADR-035), from opening to resuming, as they are stored and read. */
class IncidentDeadlinesTest {

    private static final String STAFF = "OPERATOR";

    private final UUID organisation = UUID.randomUUID();
    private final UUID calendar = UUID.randomUUID();
    private final UUID asset = UUID.randomUUID();
    private final IncidentSlaProperties targets = new IncidentSlaProperties();
    private final WorkingTimePort workingTime = mock(WorkingTimePort.class);
    private final IncidentRepository repository = mock(IncidentRepository.class);
    private final IncidentDeadlines deadlines = new IncidentDeadlines(workingTime, targets);
    private final IncidentWorkflow workflow = new IncidentWorkflow(repository);
    private final ControlIncidentUseCase control = new ControlIncidentUseCase(workflow, deadlines);

    private Incident incident;
    private Instant response;
    private Instant resolution;

    @BeforeEach
    void setUp() {
        incident = Incident.createNew(UUID.randomUUID(), organisation, UUID.randomUUID(), "Switch down", "No link", Impact.MEDIUM, Urgency.MEDIUM, Set.of(asset), null,
                targets.targetsFor(Priority.P3), "op-1");
        response = incident.getCreatedAt().plus(Duration.ofDays(1));
        resolution = incident.getCreatedAt().plus(Duration.ofDays(5));
        when(repository.findById(any(), any())).thenAnswer(call -> Mono.just(incident));
        when(repository.save(any(), any(), any())).thenReturn(Mono.empty());
        when(workingTime.dueDates(organisation, incident.getCreatedAt(), List.of(Duration.ofHours(4), Duration.ofDays(3)), "P3", asset))
                .thenReturn(Mono.just(new Deadlines(calendar, List.of(response, resolution))));
    }

    private void on(Action action) {
        control.execute(incident.getId(), organisation, action, "op-1", STAFF).block();
    }

    private void holdAndResume() {
        incident.hold("waiting for the vendor", "op-1");
        on(Action.RESUME);
    }

    @Test
    @DisplayName("the deadlines and the calendar are the ones given for the priority and the place of the asset, and are stored with the incident")
    void started() {
        deadlines.start(incident).block();

        assertEquals(List.of(response, resolution), List.of(incident.getResponseDueAt(), incident.getResolutionDueAt()));
        assertEquals(SlaClock.running(calendar), incident.getSlaClock());
        assertEquals(incident.getSlaClock(), IncidentPersistenceMapper.toDomain(IncidentPersistenceMapper.toDocument(incident)).getSlaClock());
    }

    @Test
    @DisplayName("on hold the resolution is as late as it was when it stopped; resumed, it goes where the calendar says, and the wait is kept")
    void paused() {
        deadlines.start(incident).block();
        on(Action.ACKNOWLEDGE);
        on(Action.START);
        incident.hold("waiting for the vendor", "op-1");
        Instant pausedAt = incident.getSlaClock().pausedAt();
        assertNotNull(pausedAt);
        var onHold = IncidentMapper.toResponse(incident, true, resolution.plusSeconds(1));
        assertEquals(new SlaResponse(resolution, "PENDING", pausedAt), onHold.resolution());
        assertEquals("MET", onHold.response().state());
        assertNull(onHold.response().pausedAt());

        Instant moved = resolution.plus(Duration.ofDays(2));
        when(workingTime.resumed(eq(organisation), eq(resolution), any(), eq(calendar))).thenReturn(Mono.just(moved));
        on(Action.RESUME);

        assertEquals(moved, incident.getResolutionDueAt());
        assertEquals(1, incident.getSlaClock().waits().size());
        assertEquals(new SlaResponse(moved, "PENDING", null), IncidentMapper.toResponse(incident, true, resolution.plusSeconds(1)).resolution());
        assertEquals(incident.getSlaClock(), IncidentPersistenceMapper.toDomain(IncidentPersistenceMapper.toDocument(incident)).getSlaClock());
    }

    @Test
    @DisplayName("another priority counts again from the opening, with the waits it already had; the same priority asks nothing")
    void priorityChanged() {
        deadlines.start(incident).block();
        on(Action.ACKNOWLEDGE);
        on(Action.START);
        when(workingTime.resumed(any(), any(), any(), any())).thenReturn(Mono.just(resolution));
        holdAndResume();
        Wait wait = incident.getSlaClock().waits().getFirst();
        Instant sooner = incident.getCreatedAt().plus(Duration.ofHours(8));
        Instant soonerAfterTheWait = sooner.plus(Duration.ofHours(1));
        when(workingTime.dueDates(organisation, incident.getCreatedAt(), List.of(Duration.ofMinutes(30), Duration.ofHours(8)), "P2", null))
                .thenReturn(Mono.just(new Deadlines(null, List.of(response, sooner))));
        when(workingTime.resumed(organisation, sooner, wait, null)).thenReturn(Mono.just(soonerAfterTheWait));
        UpdateIncidentUseCase update = new UpdateIncidentUseCase(workflow, targets, deadlines);

        update.execute(incident.getId(), organisation, new UpdateIncidentRequest("t", "d", Impact.HIGH, Urgency.MEDIUM, null, null), "op-1", STAFF).block();
        assertEquals(soonerAfterTheWait, incident.getResolutionDueAt());
        assertEquals(new SlaClock(null, null, List.of(wait)), incident.getSlaClock());

        update.execute(incident.getId(), organisation, new UpdateIncidentRequest("other", "d", Impact.HIGH, Urgency.MEDIUM, null, null), "op-1", STAFF).block();
        assertEquals(soonerAfterTheWait, incident.getResolutionDueAt());
    }

    @Test
    @DisplayName("with the calendar turned off, or for one from before it, the deadlines are those of the clock of the wall and never stop")
    void withoutCalendar() {
        when(workingTime.dueDates(any(), any(), any(), any(), any())).thenReturn(Mono.empty());
        Instant onTheWall = incident.getResolutionDueAt();
        deadlines.start(incident).block();
        on(Action.ACKNOWLEDGE);
        on(Action.START);
        incident.hold("waiting for the vendor", "op-1");
        assertEquals(new SlaResponse(onTheWall, "BREACHED", null), IncidentMapper.toResponse(incident, true, onTheWall.plusSeconds(1)).resolution());
        on(Action.RESUME);

        assertEquals(onTheWall, incident.getResolutionDueAt());
        assertNull(incident.getSlaClock());
        assertNull(IncidentPersistenceMapper.toDomain(IncidentPersistenceMapper.toDocument(incident)).getSlaClock());
        verify(workingTime, never()).resumed(any(), any(), any(), any());
    }
}
