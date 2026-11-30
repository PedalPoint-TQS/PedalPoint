package tqs.ua.pedalpoint.backend.user;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record ChangeRoleRequest(@Schema(example = "OPERATOR") @NotNull Role role) {
}
