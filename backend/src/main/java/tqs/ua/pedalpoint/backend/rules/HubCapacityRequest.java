package tqs.ua.pedalpoint.backend.rules;

/** The new number of docks of a hub (US-28). Checked by the service, so that a missing value gets the same 400. */
public record HubCapacityRequest(Integer capacity) {
}
