package tqs.ua.pedalpoint.backend.fleet;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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

/** Fleet management for operators; /api/operator/** needs the role OPERATOR or ADMIN (SecurityConfig). */
@RestController
@Tag(name = "Fleet (operator)", description = "Register hubs and e-bikes, take e-bikes out of the fleet or bring them back")
@SecurityRequirement(name = "bearerAuth")
public class FleetController {

    private final FleetService fleetService;

    public FleetController(FleetService fleetService) {
        this.fleetService = fleetService;
    }

    /** US-16: registers a hub. */
    @PostMapping("/api/operator/hubs")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register a hub",
            description = "Creates a hub with a unique name (case is ignored), a location and a capacity. It has no "
                    + "e-bikes and is listed to users (GET /api/hubs) right away.")
    @ApiResponse(responseCode = "201", description = "Hub registered")
    @ApiResponse(responseCode = "400", description = "Blank or too long name, \"Invalid location\" (latitude outside "
            + "-90 to 90 or longitude outside -180 to 180) or \"Capacity must be greater than 0\"",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "No valid token", content = @Content)
    @ApiResponse(responseCode = "403", description = "Not an operator or admin", content = @Content)
    @ApiResponse(responseCode = "409", description = "\"Hub name already exists\"",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public FleetHubDto registerHub(@Valid @RequestBody RegisterHubRequest request) {
        return fleetService.registerHub(request);
    }

    /** US-17: registers an e-bike at a hub. */
    @PostMapping("/api/operator/bikes")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register an e-bike",
            description = "Creates an e-bike with a unique code, a type and a battery level at a hub. It is AVAILABLE, "
                    + "or CHARGING when the battery is below the minimum to use an e-bike.")
    @ApiResponse(responseCode = "201", description = "E-bike registered")
    @ApiResponse(responseCode = "400", description = "Blank or too long code, unknown type or battery outside 0-100",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "No valid token", content = @Content)
    @ApiResponse(responseCode = "403", description = "Not an operator or admin", content = @Content)
    @ApiResponse(responseCode = "404", description = "Unknown hub",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The code already exists or the hub is full "
            + "(the reason is in `detail`)", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public FleetBikeDto register(@Valid @RequestBody RegisterBikeRequest request) {
        return fleetService.register(request);
    }

    /** US-18: takes an e-bike out of the fleet. */
    @PostMapping("/api/operator/bikes/{id}/retire")
    @Operation(summary = "Retire an e-bike",
            description = "An AVAILABLE, CHARGING or MAINTENANCE e-bike becomes RETIRED: it is not listed to users "
                    + "and does not take a dock. A reserved or used e-bike cannot be retired.")
    @ApiResponse(responseCode = "200", description = "E-bike retired")
    @ApiResponse(responseCode = "401", description = "No valid token", content = @Content)
    @ApiResponse(responseCode = "403", description = "Not an operator or admin", content = @Content)
    @ApiResponse(responseCode = "404", description = "Unknown e-bike",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The e-bike is reserved, in use or already retired "
            + "(the reason is in `detail`)", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public FleetBikeDto retire(@Parameter(description = "E-bike id") @PathVariable Long id) {
        return fleetService.retire(id);
    }

    /** US-18: brings a retired e-bike back. */
    @PostMapping("/api/operator/bikes/{id}/reactivate")
    @Operation(summary = "Reactivate a retired e-bike",
            description = "A RETIRED e-bike becomes AVAILABLE, or CHARGING when its battery is below the minimum "
                    + "to use an e-bike. It needs a free dock at its hub. "
                    + "With an open maintenance ticket, it becomes MAINTENANCE until the ticket is closed.")
    @ApiResponse(responseCode = "200", description = "E-bike reactivated")
    @ApiResponse(responseCode = "401", description = "No valid token", content = @Content)
    @ApiResponse(responseCode = "403", description = "Not an operator or admin", content = @Content)
    @ApiResponse(responseCode = "404", description = "Unknown e-bike",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The e-bike is not retired or its hub is full "
            + "(the reason is in `detail`)", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public FleetBikeDto reactivate(@Parameter(description = "E-bike id") @PathVariable Long id) {
        return fleetService.reactivate(id);
    }
}
