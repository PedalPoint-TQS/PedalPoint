package tqs.ua.pedalpoint.backend.booking;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Every minute, expires the bookings not picked up in time and assigns e-bikes to the bookings about to start.
 * Off with {@code pedalpoint.bookings.scheduler.enabled=false} (the Cucumber scenarios control the time themselves).
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(prefix = "pedalpoint.bookings.scheduler", name = "enabled", havingValue = "true",
        matchIfMissing = true)
public class BookingScheduler {

    private static final long ONE_MINUTE_MS = 60_000L;

    private final BookingService bookingService;

    public BookingScheduler(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @Scheduled(fixedDelay = ONE_MINUTE_MS, initialDelay = ONE_MINUTE_MS)
    public void processDueBookings() {
        bookingService.processDue();
    }
}
