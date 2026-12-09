package tqs.ua.pedalpoint.backend.ticket;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.rules.UsageRulesService;
import tqs.ua.pedalpoint.backend.user.AppUser;
import tqs.ua.pedalpoint.backend.user.AppUserRepository;
import tqs.ua.pedalpoint.backend.user.Role;

/**
 * Maintenance tickets with an SLA deadline (US-25 to US-27, R18-R20, R30): the operator opens and assigns them, the
 * technician closes them. An open ticket keeps its e-bike in MAINTENANCE; closing the last one returns it to service.
 */
@Service
@EnableConfigurationProperties(TicketProperties.class)
public class TicketService {

    static final String CANNOT_OPEN = "A ticket cannot be opened for an e-bike that is reserved, in use or retired";
    static final String NOT_TECHNICIAN = "User is not a technician";
    static final String ALREADY_CLOSED = "This ticket is already closed";
    static final String NOT_YOURS = "This ticket is not assigned to you";

    /** Most urgent first: CRITICAL before NORMAL, then the nearest deadline (US-26). */
    static final Comparator<MaintenanceTicket> BY_URGENCY = Comparator
            .comparing(MaintenanceTicket::getSeverity)
            .thenComparing(MaintenanceTicket::getSlaDeadline)
            .thenComparing(MaintenanceTicket::getId, Comparator.nullsLast(Comparator.naturalOrder()));

    private final TicketRepository ticketRepository;
    private final BikeRepository bikeRepository;
    private final AppUserRepository userRepository;
    private final UsageRulesService usageRules;
    private final TicketProperties properties;
    private final Clock clock;

    public TicketService(TicketRepository ticketRepository, BikeRepository bikeRepository,
            AppUserRepository userRepository, UsageRulesService usageRules, TicketProperties properties,
            Clock clock) {
        this.ticketRepository = ticketRepository;
        this.bikeRepository = bikeRepository;
        this.userRepository = userRepository;
        this.usageRules = usageRules;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * US-25 (R18, R19, R30): opens a ticket with the deadline of its severity and puts the e-bike in MAINTENANCE.
     * A reserved, used or retired e-bike cannot get a ticket.
     */
    @Transactional
    public TicketDto open(OpenTicketRequest request) {
        String code = request.bikeCode().trim();
        Bike bike = bikeRepository.findByCode(code)
                .orElseThrow(() -> new TicketNotFoundException("E-bike not found: " + code));
        if (bike.getState() == BikeState.RESERVED || bike.getState() == BikeState.IN_USE
                || bike.getState() == BikeState.RETIRED) {
            throw new TicketRejectedException(CANNOT_OPEN);
        }
        Instant now = clock.instant();
        String description = request.description() == null || request.description().isBlank()
                ? null : request.description().trim();
        MaintenanceTicket ticket = new MaintenanceTicket(bike, request.type(), request.severity(), description, now,
                now.plus(properties.deadlineFor(request.severity())));
        bike.startMaintenance();
        return TicketDto.from(ticketRepository.save(ticket), now);
    }

    /** US-25: gives an open ticket to an account with the role TECHNICIAN. */
    @Transactional
    public TicketDto assign(Long id, String technicianEmail) {
        MaintenanceTicket ticket = find(id);
        String email = normalize(technicianEmail);
        AppUser technician = userRepository.findByEmail(email)
                .orElseThrow(() -> new TicketNotFoundException("Account not found: " + email));
        if (technician.getRole() != Role.TECHNICIAN) {
            throw new TicketRejectedException(NOT_TECHNICIAN);
        }
        if (!ticket.isOpen()) {
            throw new TicketRejectedException(ALREADY_CLOSED);
        }
        ticket.assignTo(technician.getEmail());
        return TicketDto.from(ticket, clock.instant());
    }

    /** The tickets in a status (every ticket when {@code status} is null), most urgent first. */
    @Transactional(readOnly = true)
    public List<TicketDto> list(TicketStatus status) {
        List<MaintenanceTicket> tickets = status == null ? ticketRepository.findAllBy()
                : ticketRepository.findByStatus(status);
        return toDtos(tickets);
    }

    /** US-26: the open tickets assigned to the technician, CRITICAL first and then the nearest deadline. */
    @Transactional(readOnly = true)
    public List<TicketDto> mine(String technicianEmail) {
        return toDtos(ticketRepository.findByTechnicianEmailAndStatus(normalize(technicianEmail), TicketStatus.OPEN));
    }

    /**
     * US-26, US-27 (R19, R20): the assigned technician closes the ticket. Closed after the deadline it counts as an
     * SLA breach. When no other ticket of the e-bike is open, the e-bike is AVAILABLE again, or CHARGING below the
     * minimum battery.
     */
    @Transactional
    public TicketDto close(Long id, String technicianEmail) {
        MaintenanceTicket ticket = find(id);
        if (!ticket.isAssignedTo(normalize(technicianEmail))) {
            throw new NotYourTicketException(NOT_YOURS);
        }
        if (!ticket.isOpen()) {
            throw new TicketRejectedException(ALREADY_CLOSED);
        }
        Instant now = clock.instant();
        ticket.close(now);
        Bike bike = ticket.getBike();
        if (!ticketRepository.existsByBikeIdAndStatusAndIdNot(bike.getId(), TicketStatus.OPEN, ticket.getId())) {
            bike.endMaintenance(usageRules.minBatteryToUse());
        }
        return TicketDto.from(ticket, now);
    }

    private MaintenanceTicket find(Long id) {
        return ticketRepository.findById(id).orElseThrow(() -> new TicketNotFoundException("Ticket not found: " + id));
    }

    private List<TicketDto> toDtos(List<MaintenanceTicket> tickets) {
        Instant now = clock.instant();
        return tickets.stream().sorted(BY_URGENCY).map(ticket -> TicketDto.from(ticket, now)).toList();
    }

    private static String normalize(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }
}
