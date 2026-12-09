package tqs.ua.pedalpoint.backend.ticket;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The technician a ticket is given to (US-25). */
public record AssignTicketRequest(
        @Schema(description = "Email of an account with the role TECHNICIAN", example = "sofia@ua.pt")
        @NotBlank @Email @Size(max = 254) String technicianEmail) {
}
