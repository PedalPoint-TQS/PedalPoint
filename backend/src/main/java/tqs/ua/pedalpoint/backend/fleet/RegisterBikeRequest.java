package tqs.ua.pedalpoint.backend.fleet;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tqs.ua.pedalpoint.backend.bike.BikeType;

/** The data of a new e-bike (US-17). */
public record RegisterBikeRequest(
        @Schema(description = "Unique code of the e-bike", example = "EB-101")
        @NotBlank @Size(max = 20) String code,
        @Schema(description = "E_BIKE or CARGO_E_BIKE")
        @NotNull BikeType type,
        @Schema(description = "Id of the hub where the e-bike is parked", example = "1")
        @NotNull Long hubId,
        @Schema(description = "Battery level in percent, 0 to 100", example = "100")
        @NotNull @Min(0) @Max(100) Integer batteryLevel) {
}
