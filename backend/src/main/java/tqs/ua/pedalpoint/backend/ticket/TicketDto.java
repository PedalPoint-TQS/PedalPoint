package tqs.ua.pedalpoint.backend.ticket;

import java.time.Instant;

/**
 * A maintenance ticket as the operator and the technician see it. {@code outOfSla}: open past its deadline, or closed
 * late (US-27); {@code slaBreached}: closed after its deadline (R20).
 */
public record TicketDto(Long id, Long bikeId, String bikeCode, String hub, TicketType type, TicketSeverity severity,
        String description, TicketStatus status, Instant openedAt, Instant slaDeadline, String technicianEmail,
        Instant closedAt, boolean outOfSla, boolean slaBreached) {

    /** Must be called while the session is open or with the e-bike and its hub loaded. */
    static TicketDto from(MaintenanceTicket ticket, Instant now) {
        var bike = ticket.getBike();
        String hub = bike.getHub() != null ? bike.getHub().getName() : null;
        return new TicketDto(ticket.getId(), bike.getId(), bike.getCode(), hub, ticket.getType(),
                ticket.getSeverity(), ticket.getDescription(), ticket.getStatus(), ticket.getOpenedAt(),
                ticket.getSlaDeadline(), ticket.getTechnicianEmail(), ticket.getClosedAt(), ticket.isOutOfSla(now),
                ticket.isSlaBreached());
    }
}
