package tqs.ua.pedalpoint.simulator;

import java.util.ArrayList;
import java.util.List;

/** The demo fleet: the same e-bikes, hubs and batteries as the backend seed data (migration V5). */
public final class DefaultFleet {

    private DefaultFleet() {
    }

    /** Hubs and number of added e-bikes of the demo data (PDP-53), in the order the backend creates them. */
    static final String[] DEMO_HUBS = {
        "Residências", "Biblioteca", "Departamento de Informática", "Pavilhão Multiusos", "Campus de Santiago" };
    static final int[] DEMO_BIKES_PER_HUB = { 14, 9, 6, 16, 15 };

    /**
     * The fleet of the demo data of the backend (PDP-53, {@code DemoDataService}): the e-bikes above plus 60 available
     * ones and three in other states. The codes, hubs and batteries follow the same rule as the backend, because it
     * ignores the telemetry of an e-bike it does not know. With them the trips of the load test (PDP-55) can end.
     */
    public static List<SimulatedBike> createWithDemoData() {
        List<SimulatedBike> fleet = new ArrayList<>(create());
        int n = 0;
        for (int hub = 0; hub < DEMO_HUBS.length; hub++) {
            for (int i = 0; i < DEMO_BIKES_PER_HUB[hub]; i++) {
                n++;
                String prefix = n % 6 == 0 ? "PP-C" : "PP-E";
                fleet.add(SimulatedBike.dockedAt(prefix + (100 + n), DEMO_HUBS[hub], 60 + (n * 7) % 41));
            }
        }
        fleet.add(SimulatedBike.dockedAt("PP-E901", "Pavilhão Multiusos", 8));
        fleet.add(SimulatedBike.dockedAt("PP-E902", "Pavilhão Multiusos", 70));
        fleet.add(SimulatedBike.dockedAt("PP-E903", "Pavilhão Multiusos", 55));
        return List.copyOf(fleet);
    }

    public static List<SimulatedBike> create() {
        return List.of(
                SimulatedBike.dockedAt("PP-E001", "Residências", 92),
                SimulatedBike.dockedAt("PP-E002", "Residências", 64),
                SimulatedBike.dockedAt("PP-E003", "Residências", 12),
                SimulatedBike.dockedAt("PP-C001", "Residências", 80),
                SimulatedBike.dockedAt("PP-E004", "Biblioteca", 45),
                SimulatedBike.dockedAt("PP-E005", "Biblioteca", 70),
                SimulatedBike.dockedAt("PP-E006", "Departamento de Informática", 88),
                SimulatedBike.dockedAt("PP-C002", "Departamento de Informática", 55));
    }
}
