package tqs.ua.pedalpoint.backend.trip;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** Body of POST /api/trips: the code of the e-bike to unlock. */
public record StartTripRequest(@Schema(example = "PP-E001") @NotBlank String bikeCode) {
}
