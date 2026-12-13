package tqs.ua.pedalpoint.backend.payment;

import java.math.BigDecimal;
import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

/** A charge as returned by GET /api/me/charges. */
public record ChargeDto(
        @Schema(example = "3") Long id,
        @Schema(example = "DEPOSIT") ChargeType type,
        @Schema(example = "20.00") BigDecimal amount,
        @Schema(example = "HELD") ChargeStatus status,
        @Schema(example = "12", nullable = true,
                description = "Null for a deposit of an unlock that did not happen (refused, or given back)")
        Long tripId,
        @Schema(example = "10", nullable = true, description = "Overtime minutes, for an OVERTIME charge")
        Integer overtimeMinutes,
        @Schema(example = "2026-12-07T09:00:00Z") Instant createdAt,
        @Schema(example = "2026-12-07T09:55:00Z", nullable = true) Instant releasedAt) {

    static ChargeDto from(Charge charge) {
        return new ChargeDto(charge.getId(), charge.getType(), charge.getAmount(), charge.getStatus(),
                charge.getTripId(), charge.getOvertimeMinutes(), charge.getCreatedAt(), charge.getReleasedAt());
    }
}
