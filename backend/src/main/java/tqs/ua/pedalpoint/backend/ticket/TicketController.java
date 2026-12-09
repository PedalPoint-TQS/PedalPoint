package tqs.ua.pedalpoint.backend.ticket;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/**
 * Maintenance tickets. /api/operator/** needs the role OPERATOR or ADMIN and /api/technician/** the role TECHNICIAN,
 * OPERATOR or ADMIN (SecurityConfig).
 */
@RestController
@Tag(name = "Maintenance tickets", description = "Repairs and battery swaps with an SLA deadline")
@SecurityRequirement(name = "bearerAuth")
public class TicketController {

    private final TicketService ticketService;

    public TicketController(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    /** US-25: opens a ticket for an e-bike. */
    @PostMapping("/api/operator/tickets")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Open a maintenance ticket",
            description = "The SLA deadline is the opening time plus 24 hours for CRITICAL and 72 hours for NORMAL. "
                    + "The e-bike goes to MAINTENANCE and is not listed to users while the ticket is open.")
    @ApiResponse(responseCode = "201", description = "Ticket open")
    @ApiResponse(responseCode = "400", description = "Missing e-bike code, type or severity, or description too long",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "No valid token", content = @Content)
    @ApiResponse(responseCode = "403", description = "Not an operator or admin", content = @Content)
    @ApiResponse(responseCode = "404", description = "Unknown e-bike",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The e-bike is reserved, in use or retired",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public TicketDto open(@Valid @RequestBody OpenTicketRequest request) {
        return ticketService.open(request);
    }

    /** The tickets for the operator, most urgent first. */
    @GetMapping("/api/operator/tickets")
    @Operation(summary = "List tickets",
            description = "CRITICAL first, then the nearest deadline. `outOfSla` marks the open tickets past their "
                    + "deadline and the tickets closed late.")
    @ApiResponse(responseCode = "200", description = "The tickets")
    @ApiResponse(responseCode = "400", description = "Unknown status", content = @Content)
    @ApiResponse(responseCode = "401", description = "No valid token", content = @Content)
    @ApiResponse(responseCode = "403", description = "Not an operator or admin", content = @Content)
    public List<TicketDto> list(@Parameter(description = "OPEN or CLOSED; every ticket when absent")
            @RequestParam(required = false) TicketStatus status) {
        return ticketService.list(status);
    }

    /** US-25: gives a ticket to a technician. */
    @PutMapping("/api/operator/tickets/{id}/technician")
    @Operation(summary = "Assign a ticket to a technician",
            description = "Only an account with the role TECHNICIAN can get a ticket, and only while it is open.")
    @ApiResponse(responseCode = "200", description = "Ticket assigned")
    @ApiResponse(responseCode = "400", description = "Missing or invalid email",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "No valid token", content = @Content)
    @ApiResponse(responseCode = "403", description = "Not an operator or admin", content = @Content)
    @ApiResponse(responseCode = "404", description = "Unknown ticket or account",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The account is not a technician or the ticket is closed "
            + "(the reason is in `detail`)", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public TicketDto assign(@Parameter(description = "Ticket id") @PathVariable Long id,
            @Valid @RequestBody AssignTicketRequest request) {
        return ticketService.assign(id, request.technicianEmail());
    }

    /** US-26: the open tickets of the logged-in technician. */
    @GetMapping("/api/technician/tickets")
    @Operation(summary = "List my tickets",
            description = "The open tickets assigned to the logged-in technician: CRITICAL first, then the nearest "
                    + "deadline.")
    @ApiResponse(responseCode = "200", description = "My open tickets")
    @ApiResponse(responseCode = "401", description = "No valid token", content = @Content)
    @ApiResponse(responseCode = "403", description = "Not a technician, operator or admin", content = @Content)
    public List<TicketDto> mine(@AuthenticationPrincipal Jwt jwt) {
        return ticketService.mine(jwt.getSubject());
    }

    /** US-26: closes a ticket assigned to the logged-in technician. */
    @PostMapping("/api/technician/tickets/{id}/close")
    @Operation(summary = "Close my ticket",
            description = "When it was the last open ticket of the e-bike, the e-bike becomes AVAILABLE, or CHARGING "
                    + "below the minimum battery. Closed after the deadline, the ticket counts as an SLA breach.")
    @ApiResponse(responseCode = "200", description = "Ticket closed")
    @ApiResponse(responseCode = "401", description = "No valid token", content = @Content)
    @ApiResponse(responseCode = "403", description = "The ticket is not assigned to the logged-in user",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Unknown ticket",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The ticket is already closed",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public TicketDto close(@AuthenticationPrincipal Jwt jwt, @Parameter(description = "Ticket id") @PathVariable Long id) {
        return ticketService.close(id, jwt.getSubject());
    }
}
