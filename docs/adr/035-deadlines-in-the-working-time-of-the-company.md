# ADR-035: Deadlines in the Working Time of the Company

## Status
Accepted. Replaces the last two points of the decision of [ADR-032](032-sla-is-computed-when-read.md): there is a calendar, and the clock stops on hold.

## Context
The targets ran on the clock of the wall. An incident opened on a Friday afternoon was late on Saturday, and one that waited for a vendor was late for a
reason that was not of who works on it. `calendar-sla-service` knows when each company works.

## Decision
- **The calendar service is asked when the deadlines are set:** at the opening, and again when the priority changes, always counting from the opening.
  The calendar that counts is the one of the place of the first affected asset, and otherwise the default one of the company.
- **The clock stops while the incident is on hold.** What was left of the resolution target when it stopped is what is left when it is resumed. On hold,
  the target is as late as it was at that moment, and the answer says since when it stands still (`resolution.pausedAt`).
- **The waits are stored**, so a change of priority counts them again, and nobody loses the time that was not theirs.
- **The deadlines stay stored, and so does the calendar they came from.** A change of the calendar never moves a deadline that was given.
- **The calendar never stops an incident.** When it does not answer, the clock of the wall counts, and the log says so.
- **Off by default** (`CALENDAR_SLA_ENABLED`): an edition without the calendar service behaves exactly as before. So does an incident from before it.

## Consequences
- P1 runs day and night, unless the company says otherwise in its calendar.
- Opening an incident costs one more call, of at most three seconds.
- Negative: waiting for the requester is a hold like any other, so a team can stop its own clock. The audit trail has who did it, when and why.
