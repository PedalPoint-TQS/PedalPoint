# Observability (PDP-464)

The backend exposes its metrics with Spring Boot Actuator and Micrometer. Prometheus collects them and Grafana shows the
SLOs of the specification (section 3.3) and alerts on them.

```
backend  --/actuator/prometheus-->  Prometheus (7 days of data)  <--  Grafana  <--  Nginx /grafana/  <--  browser
```

## Where to look

| | Address |
|---|---|
| Grafana, on the VM | http://deti-tqs-21.ua.pt/grafana/ (UA network or VPN). Log in as `admin` with the secret `GRAFANA_ADMIN_PASSWORD`. |
| Grafana, on a development machine | http://localhost/grafana/ after `docker compose up` (user `admin`, password `admin` unless `GRAFANA_ADMIN_PASSWORD` is set) |
| Dashboard | *Dashboards -> PedalPoint -> PedalPoint: SLOs* |
| Alerts | *Alerting -> Alert rules -> folder PedalPoint* |

Prometheus has no published port and `/actuator/prometheus` is not proxied by Nginx: only the containers of the stack
reach them. (On a development machine the backend is published on 8080, so `http://localhost:8080/actuator/prometheus`
works there.)

## The dashboard

One row of numbers and one graph for each SLO, with the target as a line. The graphs use a window of 5 minutes.

| SLO | Target | Metric |
|---|---|---|
| SLO1 | `GET /api/hubs/{id}/bikes` p95 below 300 ms | `http_server_requests_seconds_bucket` |
| SLO2 | create booking and unlock p95 below 800 ms | the same, for `POST /api/bookings` and `POST /api/trips` |
| SLO3 | less than 1 % of 5xx responses | `pedalpoint_api_server_errors_seconds_count` over `pedalpoint_api_latency_seconds_count` |
| SLO4 | telemetry delay p95 below 5 s | `pedalpoint_telemetry_lag_seconds_bucket` (the e-bike's `sentAt` to the update of the e-bike, PDP-465) |
| SLO5 | availability of at least 99 % | `up{job="backend"}`: the share of the scrapes in the selected time range in which the backend answered |

The k6 load test (`load-testing.md`) checks SLO1 to SLO3 under load; the dashboard shows them for the real traffic.
`GET /api/client/metrics` (PDP-465) gives the same latency, error rate and telemetry delay for the last hour to the
backoffice.

A request that Spring Security rejects before it reaches a controller (a 401) has no endpoint name in the metrics, so it
is in the totals but not in the SLO1 and SLO2 graphs.

## Alerts

Grafana alert rules, provisioned from `infra/grafana/provisioning/alerting/slo-rules.yml`; they use the expressions of the
dashboard and are evaluated every minute.

| Rule | Fires when | Severity |
|---|---|---|
| SLO1 | hub e-bikes list p95 above 300 ms for 5 minutes | warning |
| SLO2 | booking and unlock p95 above 800 ms for 5 minutes | warning |
| SLO3 | more than 1 % of 5xx responses for 5 minutes | critical |
| SLO4 | telemetry delay p95 above 5 s for 5 minutes | warning |
| SLO5 | the backend does not answer the scrapes for 2 minutes | critical |

SLO1 to SLO4 stay OK while there is no traffic (no data is not a breach). SLO5 is an alert on the backend being down and
not on the 99 % itself: one minute without answer in an hour is already below 99 %, and every deployment restarts the
backend, so the alert would fire at every deployment. The percentage is on the dashboard.

**Notifications.** The alerts show in Grafana, but nothing is sent: the VM has no mail server, and a contact point
(email, Slack, webhook) needs an address that is not in the repository. To send them, add a contact point in *Alerting ->
Contact points* and make it the default of the notification policy.

## How it is set up

| What | Where |
|---|---|
| Prometheus configuration (scrape `backend:8080` every 15 s) | `infra/prometheus/prometheus.yml` |
| Grafana data source, dashboard provider, alert rules | `infra/grafana/provisioning/` |
| The dashboard | `infra/grafana/dashboards/slo.json` (the Grafana of the stack does not allow editing it: change the file) |
| Services, memory limits (Prometheus 192 MB, Grafana 256 MB), volumes `prometheus-data` and `grafana-data` | `docker-compose.prod.yml` (VM) and `docker-compose.yml` (development) |
| Metrics of the backend | `metrics/TechnicalMetrics` (PDP-465), `management.*` in `application.yml` |
| `/grafana/` proxy | `frontend/nginx.conf`: the name `grafana` is resolved when a request arrives, so Nginx starts also without Grafana |

The deployment (`infra/deploy/deploy.sh`) needs the secret `GRAFANA_ADMIN_PASSWORD` (see `deployment.md`) and checks that
Grafana answers; if it does not, it only prints a warning and the application is kept.

Prometheus keeps 7 days (`--storage.tsdb.retention.time`), which is enough for the iterations of the course and small
for the disk of the VM.
