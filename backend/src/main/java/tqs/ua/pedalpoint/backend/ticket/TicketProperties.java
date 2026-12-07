package tqs.ua.pedalpoint.backend.ticket;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** SLA deadlines of the tickets ({@code pedalpoint.tickets}), counted from the opening of the ticket (R18). */
@ConfigurationProperties("pedalpoint.tickets")
public record TicketProperties(Duration criticalDeadline, Duration normalDeadline) {

    public TicketProperties {
        if (criticalDeadline == null || normalDeadline == null || !criticalDeadline.isPositive()
                || !normalDeadline.isPositive()) {
            throw new IllegalArgumentException("pedalpoint.tickets deadlines must be positive durations");
        }
    }

    /** Time a ticket of this severity has before it is out of the SLA. */
    public Duration deadlineFor(TicketSeverity severity) {
        return severity == TicketSeverity.CRITICAL ? criticalDeadline : normalDeadline;
    }
}
