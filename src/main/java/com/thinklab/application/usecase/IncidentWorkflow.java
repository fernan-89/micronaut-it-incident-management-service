package com.thinklab.application.usecase;

import com.thinklab.domain.exception.IncidentAccessDeniedException;
import com.thinklab.domain.exception.IncidentNotFoundException;
import com.thinklab.domain.model.Incident;
import com.thinklab.domain.model.Incident.IncidentAuditEntry;
import com.thinklab.domain.repository.IncidentRepository;
import jakarta.inject.Singleton;
import reactor.core.publisher.Mono;

import java.util.UUID;
import java.util.function.Function;

/**
 * The common shape of every staff action on an incident: refuse a REQUESTER (ADR-031), load the incident of the tenant (another
 * tenant's is not found), let the aggregate perform the operation and persist what it did, atomically with its audit entry and only
 * if nobody else moved the incident in between (a lost race is a 409 the caller can retry).
 */
@Singleton
public class IncidentWorkflow {

    static final String REQUESTER_ROLE = "REQUESTER";

    private final IncidentRepository incidentRepository;

    public IncidentWorkflow(IncidentRepository incidentRepository) {
        this.incidentRepository = incidentRepository;
    }

    /** @param operation what the caller tried to do, in words, for the refusal message */
    public Mono<Void> apply(UUID id, UUID organisationId, String role, String operation, Function<Incident, IncidentAuditEntry> action) {
        return applyAsync(id, organisationId, role, operation, incident -> Mono.just(action.apply(incident)));
    }

    /** The same, for an action that has to ask another service before it is complete. */
    Mono<Void> applyAsync(UUID id, UUID organisationId, String role, String operation, Function<Incident, Mono<IncidentAuditEntry>> action) {
        if (REQUESTER_ROLE.equals(role)) {
            return Mono.error(new IncidentAccessDeniedException(operation));
        }
        return incidentRepository.findById(id, organisationId)
                .switchIfEmpty(Mono.error(new IncidentNotFoundException(id)))
                .flatMap(incident -> {
                    var statusBefore = incident.getStatus();
                    return action.apply(incident).flatMap(entry -> incidentRepository.save(incident, statusBefore, entry));
                });
    }
}
