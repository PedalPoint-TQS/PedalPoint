package tqs.ua.pedalpoint.backend.metrics;

import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

/** PDP-465: the university manager reads the technical health of the service. Only CLIENT_MANAGER and ADMIN (/api/client). */
@RestController
@RequestMapping("/api/client/metrics")
@Tag(name = "University manager: technical metrics", description = "Technical health of the service (CLIENT_MANAGER or ADMIN)")
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "401", description = "Missing or invalid token",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "The token does not have the CLIENT_MANAGER or ADMIN role",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
public class MetricsController {

    private final MetricsService metricsService;

    public MetricsController(MetricsService metricsService) {
        this.metricsService = metricsService;
    }

    @GetMapping
    @Operation(summary = "Read the technical metrics of the last hour",
            description = "Values from Micrometer for the last hour (a slice of 10 minutes expires at a time, so "
                    + "they cover 50 to 60 minutes): the 95th percentile of the latency of the API responses, the "
                    + "share of 5xx responses and the 95th percentile of the telemetry delay (emission of the "
                    + "reading to the update of the e-bike; readings without an emission time are not measured). "
                    + "Each value is null when there is no data yet.")
    @ApiResponse(responseCode = "200", description = "The technical metrics")
    public MetricsDto getMetrics() {
        return metricsService.metrics();
    }
}
