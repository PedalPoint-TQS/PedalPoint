package tqs.ua.pedalpoint.backend.rules;

import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PathVariable;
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
import tqs.ua.pedalpoint.backend.hub.HubDto;

/** US-28 (PDP-477): the university manager changes the capacity of a hub. Only CLIENT_MANAGER and ADMIN. */
@RestController
@RequestMapping("/api/client/hubs")
@Tag(name = "University manager: hub capacity", description = "Number of docks of each hub (CLIENT_MANAGER or ADMIN)")
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "401", description = "Missing or invalid token",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "The token does not have the CLIENT_MANAGER or ADMIN role",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
public class HubCapacityController {

    private final HubCapacityService hubCapacityService;

    public HubCapacityController(HubCapacityService hubCapacityService) {
        this.hubCapacityService = hubCapacityService;
    }

    @PutMapping("/{id}/capacity")
    @Operation(summary = "Change the capacity of a hub",
            description = "The capacity is the number of docks. It must be greater than 0 and not below the e-bikes "
                    + "parked at the hub that are not retired. It applies at once to the free docks of the hub.")
    @ApiResponse(responseCode = "200", description = "The hub with its new capacity")
    @ApiResponse(responseCode = "400", description = "The capacity is missing or not greater than 0",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No hub has this id",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The capacity is below the e-bikes parked at the hub",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    public HubDto changeCapacity(@PathVariable Long id, @RequestBody HubCapacityRequest request) {
        return hubCapacityService.changeCapacity(id, request.capacity());
    }
}
