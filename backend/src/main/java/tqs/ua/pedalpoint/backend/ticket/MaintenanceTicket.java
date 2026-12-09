package tqs.ua.pedalpoint.backend.ticket;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import tqs.ua.pedalpoint.backend.bike.Bike;

/**
 * A repair or battery swap of an e-bike, with an SLA deadline (US-25 to US-27, R18-R20). While a ticket is open the
 * e-bike is in MAINTENANCE; the service changes the e-bike, this class only keeps the ticket.
 */
@Entity
@Table(name = "maintenance_ticket")
public class MaintenanceTicket {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bike_id", nullable = false)
    private Bike bike;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TicketType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TicketSeverity severity;

    @Column(length = 500)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TicketStatus status;

    @Column(name = "opened_at", nullable = false, updatable = false)
    private Instant openedAt;

    @Column(name = "sla_deadline", nullable = false, updatable = false)
    private Instant slaDeadline;

    /** Email of the technician the ticket is assigned to; null until it is assigned. */
    @Column(name = "technician_email", length = 254)
    private String technicianEmail;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "sla_breached", nullable = false)
    private boolean slaBreached;

    protected MaintenanceTicket() {
        // for JPA
    }

    public MaintenanceTicket(Bike bike, TicketType type, TicketSeverity severity, String description, Instant openedAt,
            Instant slaDeadline) {
        this.bike = bike;
        this.type = type;
        this.severity = severity;
        this.description = description;
        this.openedAt = openedAt;
        this.slaDeadline = slaDeadline;
        this.status = TicketStatus.OPEN;
    }

    public Long getId() {
        return id;
    }

    public Bike getBike() {
        return bike;
    }

    public TicketType getType() {
        return type;
    }

    public TicketSeverity getSeverity() {
        return severity;
    }

    public String getDescription() {
        return description;
    }

    public TicketStatus getStatus() {
        return status;
    }

    public Instant getOpenedAt() {
        return openedAt;
    }

    public Instant getSlaDeadline() {
        return slaDeadline;
    }

    public String getTechnicianEmail() {
        return technicianEmail;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    /** True when the ticket was closed after its deadline (R20). */
    public boolean isSlaBreached() {
        return slaBreached;
    }

    public boolean isOpen() {
        return status == TicketStatus.OPEN;
    }

    public boolean isAssignedTo(String email) {
        return technicianEmail != null && technicianEmail.equalsIgnoreCase(email);
    }

    /**
     * US-27: an open ticket is out of the SLA once {@code now} is after its deadline (exactly at the deadline it is
     * still within it); a closed ticket is out of the SLA when it was closed late.
     */
    public boolean isOutOfSla(Instant now) {
        return isOpen() ? now.isAfter(slaDeadline) : slaBreached;
    }

    /** US-25: gives the ticket to a technician; the service checks the role. */
    public void assignTo(String email) {
        if (!isOpen()) {
            throw new IllegalStateException("Ticket " + id + " is closed");
        }
        this.technicianEmail = email;
    }

    /** US-26: closes the ticket at {@code at}; closed after the deadline it counts as an SLA breach (R20). */
    public void close(Instant at) {
        if (!isOpen()) {
            throw new IllegalStateException("Ticket " + id + " is already closed");
        }
        this.status = TicketStatus.CLOSED;
        this.closedAt = at;
        this.slaBreached = at.isAfter(slaDeadline);
    }
}
