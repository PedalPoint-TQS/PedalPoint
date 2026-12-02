package tqs.ua.pedalpoint.backend.rules;

import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** US-28: the university manager reads and changes the rules of use. Only CLIENT_MANAGER and ADMIN (/api/client). */
@RestController
@RequestMapping("/api/client/usage-rules")
@Tag(name = "University manager: usage rules", description = "Rules of use of the service (CLIENT_MANAGER or ADMIN)")
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "401", description = "Missing or invalid token",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "The token does not have the CLIENT_MANAGER or ADMIN role",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
public class UsageRulesController {

    private final UsageRulesService usageRulesService;

    public UsageRulesController(UsageRulesService usageRulesService) {
        this.usageRulesService = usageRulesService;
    }

    @GetMapping
    @Operation(summary = "Read the rules of use",
            description = "The rules in force: the last ones saved, or the initial values of the specification.")
    @ApiResponse(responseCode = "200", description = "The rules in force")
    public UsageRulesDto getRules() {
        return UsageRulesDto.from(usageRulesService.current());
    }

    @PutMapping
    @Operation(summary = "Replace the rules of use",
            description = "All rules are required. Zero, negative values and a battery above 100% are rejected and "
                    + "nothing changes. The new rules apply to the bookings and trips created after the change.")
    @ApiResponse(responseCode = "200", description = "The rules now in force")
    @ApiResponse(responseCode = "400", description = "A rule is missing or has an invalid value",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    public UsageRulesDto updateRules(@Valid @RequestBody UsageRulesDto request) {
        return UsageRulesDto.from(usageRulesService.update(request.toValues()));
    }
}
