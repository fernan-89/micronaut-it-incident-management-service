package com.thinklab.application.dto.response;

import io.micronaut.core.annotation.Nullable;
import io.micronaut.serde.annotation.Serdeable;

import java.time.Instant;

/**
 * One SLA target of an incident. {@code state} is {@code PENDING} (still running, not yet late), {@code MET} or {@code BREACHED} (late,
 * whether it is still running or it finished late) - worked out when the incident is read, not by a background job (ADR-032).
 *
 * @param pausedAt since when the clock stands still because the incident is on hold, or none while it runs (ADR-035)
 */
@Serdeable
public record SlaResponse(Instant dueAt, String state, @Nullable Instant pausedAt) {}
