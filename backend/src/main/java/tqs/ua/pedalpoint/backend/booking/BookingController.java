package tqs.ua.pedalpoint.backend.booking;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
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
@Tag(name = "Bookings", description = "Book an e-bike type at a hub for a period")
@SecurityRequirement(name = "bearerAuth")
public class BookingController {

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    /** US-05: books an e-bike type at a hub for a period. */
    @PostMapping("/api/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Book an e-bike type at a hub for a period",
            description = "The period starts in the future, at most `maxBookingAdvanceDays` ahead, and lasts at most "
                    + "`maxTripDurationMinutes` (usage rules). The hub must have enough usable e-bikes of the type for "
                    + "all the overlapping bookings. An e-bike is assigned 10 minutes before the start.")
    @ApiResponse(responseCode = "201", description = "Booking confirmed")
    @ApiResponse(responseCode = "400", description = "Missing field or invalid period (the reason is in `detail`)",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "No valid token", content = @Content)
    @ApiResponse(responseCode = "404", description = "Unknown hub",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "No e-bikes of the type are free for the period, or the user "
            + "already has an active booking or trip (the reason is in `detail`)",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public BookingDto create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateBookingRequest request) {
        return bookingService.create(jwt.getSubject(), request);
    }

    /** The bookings of the logged-in user. */
    @GetMapping("/api/bookings")
    @Operation(summary = "List my bookings", description = "Only the bookings of the logged-in user, earliest first.")
    @ApiResponse(responseCode = "200", description = "The user's bookings")
    @ApiResponse(responseCode = "401", description = "No valid token", content = @Content)
    public List<BookingDto> findMine(@AuthenticationPrincipal Jwt jwt) {
        return bookingService.findMine(jwt.getSubject());
    }

    /** Cancels a confirmed booking; an assigned e-bike becomes available again. */
    @DeleteMapping("/api/bookings/{id}")
    @Operation(summary = "Cancel a booking", description = "Only a CONFIRMED booking of the user can be cancelled.")
    @ApiResponse(responseCode = "200", description = "Booking cancelled")
    @ApiResponse(responseCode = "401", description = "No valid token", content = @Content)
    @ApiResponse(responseCode = "403", description = "The booking belongs to another user",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Unknown booking",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The booking is no longer confirmed",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public BookingDto cancel(@AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "Booking id") @PathVariable Long id) {
        return bookingService.cancel(jwt.getSubject(), id);
    }
}
