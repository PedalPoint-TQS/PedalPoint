# Load test (k6)

A k6 test checks the SLOs of the specification (section 3.3) on the critical flow: list the e-bikes of a hub, book,
unlock, end the trip. The script is `loadtest/k6/critical-flow.js`; the workflow `.github/workflows/loadtest.yml` runs it
on the VM. It is run by hand, not on every build.

## What it checks

| SLO | Metric | k6 threshold |
|---|---|---|
| SLO1 | `GET /api/hubs/{id}/bikes` | p95 < 300 ms with 50 virtual users |
| SLO2 | create a booking, unlock | p95 < 800 ms with 50 virtual users (one threshold for each) |
| SLO3 | 5xx responses of the flow | < 1 % |
| (functional) | every step did what it should (`checks`) | > 99 % |
| (functional) | trips that did not end | 0 |

SLO4 (telemetry delay) and SLO5 (availability) are not load-test metrics.

How a virtual user works:

1. `setup` spreads the users over the hubs, never more users at a hub than available e-bikes (so that the test does not
   fail only because the e-bikes ran out).
2. Each user logs in as `load-NN@ua.pt` (demo data, PDP-53; one account per user, because a user can have only one active
   booking or trip) and cancels what a stopped run left behind.
3. Each iteration: list the e-bikes of the hub, book an e-bike starting in 30 s (a booking that starts within 10 minutes
   gets its e-bike at once, R6), unlock the e-bike of the booking, and end the trip.
4. **Ending a trip waits for telemetry.** A trip ends only when the e-bike has reported that it is locked at a hub, and the
   simulator reports at every tick (60 s). The script tries every 5 s for up to 150 s. This wait is not in any SLO, but a
   trip that never ends fails the test, so that the e-bikes are back at the hubs for the next run.

For this the simulator has to know the e-bikes of the demo data: `SIMULATOR_DEMO_FLEET=true` (set by
`docker-compose.prod.yml` when the demo data is on). Without it the e-bikes of the demo data send no telemetry, and
every trip would time out.

## Run it on the VM

*Actions -> Load test -> Run workflow* on `main` (the workflow file has to be on `main`). Inputs: the virtual users (50 or
fewer: there are 50 accounts) and the iterations of each (3 takes about 4 minutes). It needs the demo data
(`PEDALPOINT_DEMO_PASSWORD`, see `deployment.md`), and checks that it exists before starting. The result is in the job
summary and in the artifact `k6-results` (`summary.json` has all the metrics).

The job runs on the VM, against `http://localhost`: the load does not cross the university network, so the numbers are
those of the application, on a machine of 2 CPUs and 3.7 GB that also runs the database, the broker and k6. It shares
the concurrency group of the deployment, so a deployment and a load test do not overlap.

## Run it on a development machine

```bash
# the stack with the demo data (images built locally, see docker-compose.prod.yml)
export REGISTRY=local TAG=t POSTGRES_PASSWORD=... PEDALPOINT_JWT_SECRET=... \
       PEDALPOINT_DEMO_ENABLED=true PEDALPOINT_DEMO_PASSWORD=Local-demo-pass-1 FRONTEND_PORT=8099
docker compose -f docker-compose.prod.yml -p pdp55test up -d

docker run --rm --network host -v "$PWD/loadtest/k6:/scripts:ro" \
  -e BASE_URL=http://localhost:8099 -e LOAD_PASSWORD=Local-demo-pass-1 -e ITERATIONS=2 \
  grafana/k6:2.4.0 run /scripts/critical-flow.js
```

## Results

The first run on the VM decides the final values of the SLOs (open question of the specification).

| Run | Users | SLO1 p95 | Booking p95 | Unlock p95 | 5xx | Result |
|---|---|---|---|---|---|---|
| development machine (reference, not the VM), 2 flows each | 50 | 168 ms | 229 ms | 141 ms | 0 % | all thresholds met |
| VM, first run (2026-12-16, 3 flows each) | 50 | 341 ms | 513 ms | 469 ms | 0 % | SLO1 threshold (300 ms) not met; all others met |

The VM run is slower than the development machine on the list of e-bikes (341 ms against 168 ms; mean 99 ms, max
528 ms). The machine has 2 CPUs and also runs the database, the broker, Prometheus, Grafana and k6. There were no 5xx
responses, no failed checks and no trip left open. The final SLO values are to be agreed with the Product Owner.

## Limits to keep in mind

- Bookings of one hub are made one at a time (the hub is locked, to avoid giving the last e-bike twice), so the booking
  latency grows with the users at the same hub.
- A user whose trip is still active when the run stops is blocked until it ends (the next simulator tick, once the
  trip can be listed, or by hand). Where `GET /api/trips` does not exist, the script cannot find it.
