package tqs.ua.pedalpoint.backend.user;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @Schema(example = "ana@ua.pt", description = "Must be an @ua.pt address; case and surrounding spaces are ignored")
        @NotBlank String email,

        @Schema(example = "Secret123!", minLength = PASSWORD_MIN_LENGTH, maxLength = PASSWORD_MAX_LENGTH)
        @NotBlank @Size(min = PASSWORD_MIN_LENGTH, max = PASSWORD_MAX_LENGTH) String password,

        @Schema(example = "STUDENT")
        @NotNull UserProfile profile) {

    /** Password length rule, shared with the admin bootstrap. BCrypt only uses the first 72 bytes. */
    public static final int PASSWORD_MIN_LENGTH = 8;
    public static final int PASSWORD_MAX_LENGTH = 72;
}
