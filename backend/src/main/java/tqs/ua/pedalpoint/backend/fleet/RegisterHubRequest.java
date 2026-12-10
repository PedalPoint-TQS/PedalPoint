package tqs.ua.pedalpoint.backend.fleet;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The data of a new hub (US-16). The location and the capacity are checked by the service, not by annotations, so
 * that the operator gets the messages of the story ("Invalid location", "Capacity must be greater than 0").
 */
public record RegisterHubRequest(
        @Schema(description = "Unique name of the hub (case is ignored)", example = "Reitoria")
        @NotBlank @Size(max = 100) String name,
        @Schema(description = "Latitude in degrees, -90 to 90", example = "40.6303")
        Double latitude,
        @Schema(description = "Longitude in degrees, -180 to 180", example = "-8.6574")
        Double longitude,
        @Schema(description = "Number of docks, greater than 0", example = "6")
        Integer capacity) {
}
