package tqs.ua.pedalpoint.backend.trip;

/** The trip cannot end at a full hub (R9); carries the nearest hub with free docks, if any. */
public class HubFullException extends TripRejectedException {

    private final String suggestedHub;

    public HubFullException(String suggestedHub) {
        super(TripService.HUB_FULL);
        this.suggestedHub = suggestedHub;
    }

    /** Name of the nearest hub with free docks, or null when no hub with a known location has free docks. */
    public String getSuggestedHub() {
        return suggestedHub;
    }
}
