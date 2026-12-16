package tqs.ua.pedalpoint.backend.metrics;

import java.time.Duration;
import java.util.OptionalDouble;
import java.util.concurrent.TimeUnit;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.distribution.CountAtBucket;
import io.micrometer.core.instrument.distribution.HistogramSnapshot;
import io.micrometer.core.instrument.distribution.ValueAtPercentile;

import org.springframework.stereotype.Component;

/**
 * The Micrometer meters of the technical health of the service (NFR8, PDP-465): the latency and the 5xx responses of
 * the API and the delay of the telemetry. Each meter keeps only the last hour: its distribution statistics expire
 * after {@link #WINDOW}, in {@link #BUFFERS} slices, so a value covers between 50 and 60 minutes.
 *
 * <p>A second boundary far above any real duration makes each meter also count the measures in its window, which a
 * timer does not do otherwise (its count never expires).
 */
@Component
public class TechnicalMetrics {

    /** How long a measure counts. */
    public static final Duration WINDOW = Duration.ofHours(1);

    private static final int BUFFERS = 6;
    private static final double P95 = 0.95;
    /** Boundary that every measure is below: the count at it is the number of measures in the window. */
    private static final Duration EVERYTHING = Duration.ofDays(365);

    private final Timer apiLatency;
    private final Timer apiServerErrors;
    private final Timer telemetryLag;

    public TechnicalMetrics(MeterRegistry registry) {
        this.apiLatency = windowed("pedalpoint.api.latency", registry);
        this.apiServerErrors = windowed("pedalpoint.api.server.errors", registry);
        this.telemetryLag = windowed("pedalpoint.telemetry.lag", registry);
    }

    private static Timer windowed(String name, MeterRegistry registry) {
        return Timer.builder(name)
                .publishPercentiles(P95)
                // buckets for the SLO panels of Grafana (PDP-464), between 1 ms and 1 minute
                .publishPercentileHistogram()
                .minimumExpectedValue(Duration.ofMillis(1))
                .maximumExpectedValue(Duration.ofMinutes(1))
                .serviceLevelObjectives(EVERYTHING)
                .distributionStatisticExpiry(WINDOW)
                .distributionStatisticBufferLength(BUFFERS)
                .register(registry);
    }

    /** Records a response of the API; a 5xx response also counts as an error. */
    public void recordRequest(Duration duration, int httpStatus) {
        apiLatency.record(duration);
        if (httpStatus >= 500) {
            apiServerErrors.record(duration);
        }
    }

    /** Records the time between the emission of a telemetry reading and the update of the e-bike. */
    public void recordTelemetryLag(Duration lag) {
        telemetryLag.record(lag.isNegative() ? Duration.ZERO : lag);
    }

    /** 95th percentile of the latency of the API responses of the last hour, in milliseconds. */
    public OptionalDouble apiLatencyP95Millis() {
        return p95(apiLatency, TimeUnit.MILLISECONDS);
    }

    /** 95th percentile of the telemetry delay of the last hour, in seconds. */
    public OptionalDouble telemetryLagP95Seconds() {
        return p95(telemetryLag, TimeUnit.SECONDS);
    }

    /** 5xx responses over all the API responses of the last hour, 0 to 1. */
    public OptionalDouble errorRate() {
        double total = countInWindow(apiLatency);
        if (total == 0) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(countInWindow(apiServerErrors) / total);
    }

    private static OptionalDouble p95(Timer timer, TimeUnit unit) {
        HistogramSnapshot snapshot = timer.takeSnapshot();
        if (countInWindow(snapshot) == 0) {
            return OptionalDouble.empty();
        }
        for (ValueAtPercentile value : snapshot.percentileValues()) {
            if (value.percentile() == P95) {
                return OptionalDouble.of(value.value(unit));
            }
        }
        return OptionalDouble.empty();
    }

    private static double countInWindow(Timer timer) {
        return countInWindow(timer.takeSnapshot());
    }

    private static double countInWindow(HistogramSnapshot snapshot) {
        double count = 0;
        for (CountAtBucket bucket : snapshot.histogramCounts()) {
            if (bucket.bucket(TimeUnit.NANOSECONDS) >= EVERYTHING.toNanos()) {
                count = Math.max(count, bucket.count());
            }
        }
        return count;
    }
}
