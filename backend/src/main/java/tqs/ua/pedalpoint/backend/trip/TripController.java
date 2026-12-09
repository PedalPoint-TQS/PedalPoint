package tqs.ua.pedalpoint.backend.trip;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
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

@RestController
@Tag(name = "Trips", description = "Unlock an e-bike and end the trip at a hub")
@SecurityRequirement(name = "bearerAuth")
public class TripController {

    private final TripService tripService;

    public TripController(TripService tripService) {
        this.tripService = tripService;
    }

    /** US-06: unlocks an e-bike and starts a trip. */
    @PostMapping("/api/trips")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Unlock an e-bike and start a trip",
            description = "Only an AVAILABLE e-bike can be unlocked, and the user cannot have another active "
                    + "booking or trip. The deposit is held on the user's card; then the e-bike becomes IN_USE and "
                    + "leaves the hub.")
    @ApiResponse(responseCode = "201", description = "Trip started")
    @ApiResponse(responseCode = "400", description = "Missing e-bike code",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "No valid token", content = @Content)
    @ApiResponse(responseCode = "404", description = "Unknown e-bike",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The e-bike is charging, reserved or not available, "
            + "the user already has an active booking or trip, or the deposit could not be held "
            + "(the reason is in `detail`)",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public TripDto start(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody StartTripRequest request) {
        return tripService.start(jwt.getSubject(), request.bikeCode());
    }

    /** The trips of the logged-in user (PDP-48, "My activity" in the web UI). */
    @GetMapping("/api/trips")
    @Operation(summary = "List my trips",
            description = "Only the trips of the logged-in user: the active trip first, then the ended trips, "
                    + "the most recently ended first.")
    @ApiResponse(responseCode = "200", description = "The user's trips (can be empty)")
    @ApiResponse(responseCode = "401", description = "No valid token", content = @Content)
    public List<TripDto> findMine(@AuthenticationPrincipal Jwt jwt) {
        return tripService.findMine(jwt.getSubject());
    }

    /** US-07: ends the trip when the e-bike is locked at a hub with free docks. */
    @PostMapping("/api/trips/{id}/end")
    @Operation(summary = "End a trip at a hub",
            description = "The trip ends only when the last telemetry reports the e-bike LOCKED at a hub with free "
                    + "docks. At a full hub the trip goes on and `suggestedHub` names the nearest hub with free docks. "
                    + "When it ends, the minutes over the included time are charged (`overtimeMinutes`, "
                    + "`overtimeCost`) and the deposit is released.")
    @ApiResponse(responseCode = "200", description = "Trip ended")
    @ApiResponse(responseCode = "401", description = "No valid token", content = @Content)
    @ApiResponse(responseCode = "403", description = "The trip belongs to another user",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Unknown trip",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The e-bike is not locked at a hub, the hub is full "
            + "(with `suggestedHub`), or the trip has already ended",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public TripDto end(@AuthenticationPrincipal Jwt jwt, @Parameter(description = "Trip id") @PathVariable Long id) {
        return tripService.end(jwt.getSubject(), id);
    }
}
