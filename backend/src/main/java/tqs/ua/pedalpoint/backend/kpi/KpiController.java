package tqs.ua.pedalpoint.backend.kpi;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

/** US-33: the university manager reads the business KPIs of a period. Only CLIENT_MANAGER and ADMIN (/api/client). */
@RestController
@RequestMapping("/api/client/kpis")
@Tag(name = "University manager: KPIs", description = "Business KPIs of the service (CLIENT_MANAGER or ADMIN)")
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "401", description = "Missing or invalid token",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "The token does not have the CLIENT_MANAGER or ADMIN role",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
public class KpiController {

    private final KpiService kpiService;

    public KpiController(KpiService kpiService) {
        this.kpiService = kpiService;
    }

    @GetMapping
    @Operation(summary = "Read the business KPIs of a period",
            description = "The period goes from 00:00 of `from` to the end of `to` (both included), in UTC, the zone of "
                    + "the application clock, and is cut at the current time. The requested period has at most 366 "
                    + "days. Utilization: time IN_USE over the time "
                    + "in service (not RETIRED). Availability: share of the time in service not in MAINTENANCE "
                    + "(CHARGING counts as available, R21), with the SLA target. An e-bike registered during the "
                    + "period counts from its registration. Trips per day: trips started on each day up to today, "
                    + "days without trips included. Mean time to repair: mean of closedAt - openedAt of the tickets "
                    + "closed in the period. Rates have 3 decimals and the mean time to repair 1 decimal (rounded "
                    + "half up); they are null when the period has no time in service or no closed ticket.")
    @ApiResponse(responseCode = "200", description = "The KPIs of the period")
    @ApiResponse(responseCode = "400",
            description = "A date is missing or invalid, `from` is after `to`, or the period has more than 366 days",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    public KpiDto getKpis(
            @Parameter(description = "First day of the period (YYYY-MM-DD)", example = "2026-12-01")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @Parameter(description = "Last day of the period, included (YYYY-MM-DD)", example = "2026-12-31")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return kpiService.kpis(from, to);
    }
}
