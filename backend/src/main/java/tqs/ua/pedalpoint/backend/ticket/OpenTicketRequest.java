package tqs.ua.pedalpoint.backend.ticket;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A new maintenance ticket (US-25). */
public record OpenTicketRequest(
        @Schema(description = "Code of the e-bike", example = "EB-003")
        @NotBlank @Size(max = 20) String bikeCode,
        @Schema(description = "REPAIR or BATTERY_SWAP")
        @NotNull TicketType type,
        @Schema(description = "CRITICAL (24 h) or NORMAL (72 h)")
        @NotNull TicketSeverity severity,
        @Schema(description = "What is wrong (optional)", example = "Front brake does not work")
        @Size(max = 500) String description) {
}
