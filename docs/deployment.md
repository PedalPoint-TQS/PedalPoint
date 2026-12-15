# Deployment (continuous delivery)

Every merge into `main` is deployed to the group's virtual machine once CI is green.

```
merge to main -> CI (lint, build, tests, quality gate) -> CD: publish -> images in GHCR -> CD: deploy -> VM
                                                      (GitHub runner)                     (self-hosted runner)
```

- **publish** builds the `backend`, `frontend` and `simulator` images on GitHub (never on the VM: it is too small) and
  pushes them to `ghcr.io/<owner>/pedalpoint-<service>:<commit SHA>`.
- **deploy** runs on a self-hosted runner installed on the VM. The VM is on the university network, so GitHub cannot
  reach it; the runner connects out to GitHub instead. It runs `infra/deploy/deploy.sh`, which pulls the images, starts
  `docker-compose.prod.yml`, checks that the web UI and the API answer, and **goes back to the previous version if they
  do not**.
- The workflow is `.github/workflows/cd.yml`. It only runs after a CI run of a push to `main` (or by hand on `main`),
  never for pull requests: the runner executes code on the VM, and the repository is public.

## The VM

| | |
|---|---|
| Host | `deti-tqs-21.ua.pt` (reachable from the university network or through its VPN) |
| Resources | 2 CPUs, 3.7 GB RAM, 56 GB free disk, Ubuntu 24.04 |
| Stack memory limits | db 256 MB, mosquitto 32 MB, backend 640 MB (heap 384 MB), simulator 128 MB, frontend 32 MB, Prometheus 192 MB, Grafana 256 MB |
| Published port | 80 (web UI, and Grafana at `/grafana/`, see `observability.md`); the API is reached through Nginx at `/api`, and its documentation at `/swagger-ui.html` (Swagger UI) and `/v3/api-docs` (OpenAPI). The database and the broker are not published. |

## One-time setup

### 1. Install Docker on the VM

Connect with `ssh <user>@deti-tqs-21.ua.pt` (on Windows with the VPN on, use PowerShell: WSL does not use the VPN).

```bash
sudo apt-get update
sudo apt-get install -y docker.io docker-compose-v2 curl
sudo systemctl enable --now docker
sudo usermod -aG docker "$USER"      # then log out and in again
docker compose version               # must print v2.x

# the disk is small: limit the size of the container logs
echo '{"log-driver":"json-file","log-opts":{"max-size":"10m","max-file":"3"}}' | sudo tee /etc/docker/daemon.json
sudo systemctl restart docker
```

Check the architecture with `uname -m`: `x86_64` is what `cd.yml` builds (`linux/amd64`). For `aarch64`, change `platforms` in
`cd.yml` and use the ARM64 runner.

### 2. Install the self-hosted runner (needs admin rights on the repository: the owners of `PedalPoint-TQS`)

1. GitHub: *Settings -> Actions -> Runners -> New self-hosted runner -> Linux*. Follow the download and `./config.sh`
   commands shown there, on the VM. The registration token expires after one hour.
2. When `config.sh` asks for labels, add `pedalpoint-vm`.
3. Install it as a service, so that it survives reboots:
   ```bash
   sudo ./svc.sh install && sudo ./svc.sh start && sudo ./svc.sh status
   ```
4. The runner's user must be in the `docker` group (step 1). The runner must show as *Idle* in the Runners page.

### 3. Secrets (needs admin rights)

*Settings -> Secrets and variables -> Actions* (or the secrets of the environment `production`):

| Secret | Value |
|---|---|
| `POSTGRES_PASSWORD` | a random password, for example `openssl rand -base64 24` |
| `PEDALPOINT_JWT_SECRET` | at least 32 bytes, for example `openssl rand -base64 48` |
| `GRAFANA_ADMIN_PASSWORD` | the password of the Grafana user `admin` (PDP-464); **required**: without it the deployment fails with `required variable GRAFANA_ADMIN_PASSWORD is missing`. Set it before the first deployment with Grafana. It only applies when Grafana creates its data: to change it later, use *Profile -> Change password* in Grafana, or remove the volume `pedalpoint_grafana-data`. |
| `PEDALPOINT_ADMIN_EMAIL`, `PEDALPOINT_ADMIN_PASSWORD` | optional: the first admin account (created at startup if it does not exist) |
| `PEDALPOINT_DEMO_PASSWORD` | optional: 8 to 72 characters; turns on the demo data (see below) and is the password of its accounts |

The database keeps the password it was created with. Changing `POSTGRES_PASSWORD` later needs the volume to be
recreated (`docker volume rm pedalpoint_db-data`, which deletes the data).

### 4. Repository settings for the public repository

*Settings -> Actions -> General -> Approval for running fork pull request workflows from contributors*:
*Require approval for all external contributors*.
Do not use the runner (`runs-on: [self-hosted, ...]`) in any workflow that runs for pull requests.

## Demo data (PDP-53)

With the secret `PEDALPOINT_DEMO_PASSWORD` set, the backend adds representative synthetic data at startup
(`demo/DemoDataService`). It only adds what is missing and never changes or deletes existing rows, so it runs at every
deployment. Without the secret nothing is added.

| What | Content |
|---|---|
| Hubs | the 3 of the Flyway seed plus `Pavilhão Multiusos` and `Campus de Santiago` (30 docks each) |
| E-bikes | 60 available (50 e-bikes, 10 cargo e-bikes, battery 60-100 %, all five hubs, free docks left at each) plus one `CHARGING`, one `MAINTENANCE` and one `RETIRED` (`PP-E901` to `PP-E903`) |
| Accounts | `demo-operator@ua.pt`, `demo-technician@ua.pt`, `demo-manager@ua.pt`, `demo-client@ua.pt` (one per role) and `load-01@ua.pt` to `load-50@ua.pt` (one per virtual user of the k6 test, PDP-55); all with the demo password |
| History | 6 ended trips of `demo-client@ua.pt` between hubs, in the last 6 days |

The added e-bikes are in the simulator's fleet only while `SIMULATOR_DEMO_FLEET` is on (the compose file turns it on with the demo data); otherwise they get no telemetry.
The k6 load test (`docs/load-testing.md`) uses the accounts `load-NN@ua.pt`, and needs the simulator to report the added e-bikes to end its trips.
To reset the data, remove the volume (`docker volume rm pedalpoint_db-data`; it deletes everything) and deploy again.

## First deployment and check

1. *Actions -> CD -> Run workflow* on `main`, or merge a pull request.
2. Wait for the `deploy` job to finish. It ends with `Deployment of <sha> succeeded`.
3. From the university network: open `http://deti-tqs-21.ua.pt/`, or `curl http://deti-tqs-21.ua.pt/api/hubs`.
4. The API documentation: open `http://deti-tqs-21.ua.pt/swagger-ui.html`. The page and `/v3/api-docs` are public (the protected endpoints still need a token: log in with `POST /api/auth/login`, press *Authorize* and paste it). The smoke test of every deployment checks both.

## Operations

```bash
# on the VM, in the runner's workspace (the folder that contains docker-compose.prod.yml)
docker compose -f docker-compose.prod.yml -p pedalpoint ps
docker compose -f docker-compose.prod.yml -p pedalpoint logs --tail 100 backend
cat ~/.pedalpoint/last-good-tag                 # the version that last passed the smoke test
```

- **Rollback is automatic** when the smoke test fails. The job then fails, and the previous version keeps running.
- **Manual rollback**: *Run workflow* is always the current `main`. To go back to an older commit, revert it on `main`
  with a pull request (the history stays honest) and let CD deploy the revert.
- **Database after a rollback**: the older backend runs on a schema that may have newer Flyway migrations. Flyway
  ignores future migrations by default, but a migration that drops or renames a column would break the older version,
  so such migrations must be done in two steps.
- **Backup of the data**: `docker exec pedalpoint-db-1 pg_dump -U pp pedalpoint > pedalpoint.sql`.

## Troubleshooting

| Symptom | Likely cause |
|---|---|
| `deploy` waits forever ("Waiting for a runner") | the runner is offline (`sudo ./svc.sh status`) or has no label `pedalpoint-vm` |
| `pull access denied` / `unauthorized` | the package is not linked to the repository: the first `publish` run links it (label `org.opencontainers.image.source`); or the package is private and the repository has no access (*Package settings -> Manage Actions access*) |
| `required variable ... is missing` | a secret is not set |
| backend restarts in a loop | `docker compose ... logs backend`: out of memory (raise `mem_limit` and `-Xmx` together) or wrong database password |
