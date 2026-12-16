package tqs.ua.pedalpoint.backend.metrics;

import java.io.IOException;
import java.time.Duration;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Measures every response of the API (/api/**) for {@link TechnicalMetrics}. It runs before Spring Security, so the
 * time includes authentication. A request that ends with an exception counts as a 500.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ApiMetricsFilter extends OncePerRequestFilter {

    private final TechnicalMetrics metrics;

    public ApiMetricsFilter(TechnicalMetrics metrics) {
        this.metrics = metrics;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long start = System.nanoTime();
        int status = HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
        try {
            chain.doFilter(request, response);
            status = response.getStatus();
        } finally {
            metrics.recordRequest(Duration.ofNanos(System.nanoTime() - start), status);
        }
    }
}
