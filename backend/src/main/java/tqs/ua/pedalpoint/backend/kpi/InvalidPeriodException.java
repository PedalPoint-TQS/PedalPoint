package tqs.ua.pedalpoint.backend.kpi;

/** The period of the KPIs is not valid (HTTP 400). */
public class InvalidPeriodException extends RuntimeException {

    public InvalidPeriodException(String message) {
        super(message);
    }
}
