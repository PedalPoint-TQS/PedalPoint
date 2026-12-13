package tqs.ua.pedalpoint.backend.ticket;

import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TicketRepository extends JpaRepository<MaintenanceTicket, Long> {

    /** Tickets in a status, with the e-bike and its hub loaded for the response. */
    @EntityGraph(attributePaths = { "bike", "bike.hub" })
    List<MaintenanceTicket> findByStatus(TicketStatus status);

    /** Every ticket, with the e-bike and its hub loaded for the response. */
    @EntityGraph(attributePaths = { "bike", "bike.hub" })
    List<MaintenanceTicket> findAllBy();

    /** Tickets of a technician in a status, with the e-bike and its hub loaded for the response. */
    @EntityGraph(attributePaths = { "bike", "bike.hub" })
    List<MaintenanceTicket> findByTechnicianEmailAndStatus(String technicianEmail, TicketStatus status);

    /** Whether the e-bike has a ticket in the status; a reactivated e-bike with an open ticket goes to MAINTENANCE. */
    boolean existsByBikeIdAndStatus(Long bikeId, TicketStatus status);

    /** Other tickets of the e-bike still in the status; the e-bike leaves MAINTENANCE when none is open (R19). */
    boolean existsByBikeIdAndStatusAndIdNot(Long bikeId, TicketStatus status, Long id);

    /** Tickets closed in [start, end), for the mean time to repair (PDP-460). */
    List<MaintenanceTicket> findByClosedAtGreaterThanEqualAndClosedAtLessThan(Instant start, Instant end);
}
