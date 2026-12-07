package tqs.ua.pedalpoint.backend.ticket;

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

    /** Other tickets of the e-bike still in the status; the e-bike leaves MAINTENANCE when none is open (R19). */
    boolean existsByBikeIdAndStatusAndIdNot(Long bikeId, TicketStatus status, Long id);
}
