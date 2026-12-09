package tqs.ua.pedalpoint.backend.payment;

import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

/** The charges of the logged-in user (US-39, US-12). Any role with a valid token. */
@RestController
@Tag(name = "Charges", description = "Deposits and overtime of my trips")
@SecurityRequirement(name = "bearerAuth")
public class ChargeController {

    private final ChargeService chargeService;

    public ChargeController(ChargeService chargeService) {
        this.chargeService = chargeService;
    }

    @GetMapping("/api/me/charges")
    @Operation(summary = "List my charges",
            description = "Only the charges of the logged-in user, the most recent first. A DEPOSIT is HELD while "
                    + "the trip is active and RELEASED when it ends; OVERTIME is CHARGED when the trip ends. A payment "
                    + "the gateway refused is FAILED.")
    @ApiResponse(responseCode = "200", description = "My charges (can be empty)")
    @ApiResponse(responseCode = "401", description = "No valid token", content = @Content)
    public List<ChargeDto> mine(@AuthenticationPrincipal Jwt jwt) {
        return chargeService.mine(jwt.getSubject());
    }
}
