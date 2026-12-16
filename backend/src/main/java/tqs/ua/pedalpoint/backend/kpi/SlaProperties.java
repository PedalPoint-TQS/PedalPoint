package tqs.ua.pedalpoint.backend.kpi;

import java.math.BigDecimal;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** SLA of the contract ({@code pedalpoint.sla}): the availability target, a share between 0 and 1 (R21). */
@ConfigurationProperties("pedalpoint.sla")
public record SlaProperties(BigDecimal availabilityTarget) {

    public SlaProperties {
        if (availabilityTarget == null || availabilityTarget.signum() <= 0 || availabilityTarget.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("pedalpoint.sla.availability-target must be greater than 0 and at most 1");
        }
    }
}
