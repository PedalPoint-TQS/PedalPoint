package tqs.ua.pedalpoint.backend.user;

import java.util.List;

import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

/** Account and role management. Access to /api/admin/** is limited to ADMIN in SecurityConfig. */
@RestController
@RequestMapping("/api/admin/users")
@Tag(name = "Admin: users", description = "Account and role management (ADMIN only)")
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "401", description = "Missing or invalid token",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "403", description = "The token does not have the ADMIN role",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
public class AdminUserController {

    private final UserService userService;

    public AdminUserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    @Operation(summary = "List all accounts", description = "Ordered by email. Password hashes are never returned.")
    @ApiResponse(responseCode = "200", description = "All accounts")
    public List<UserDto> listUsers() {
        return userService.listUsers();
    }

    @PatchMapping("/{id}/role")
    @Operation(summary = "Change the role of an account",
            description = "The new role applies from the user's next login; tokens already issued keep the old role until they expire.")
    @ApiResponse(responseCode = "200", description = "The updated account")
    @ApiResponse(responseCode = "400", description = "Missing or unknown role",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No account with this id",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    public UserDto changeRole(@Parameter(description = "Account id") @PathVariable Long id,
            @Valid @RequestBody ChangeRoleRequest request) {
        return userService.changeRole(id, request.role());
    }
}
