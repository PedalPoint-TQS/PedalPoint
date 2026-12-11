// Load test of the critical flow (PDP-55): list the e-bikes of a hub, book, unlock, end the trip.
// It checks the SLOs of docs/PedalPoint_Product_Specification.pdf (section 3.3) with k6 thresholds:
//   SLO1  GET /api/hubs/{id}/bikes             p95 < 300 ms
//   SLO2  create a booking and unlock          p95 < 800 ms
//   SLO3  5xx responses of the flow            < 1 %
// The accounts load-01 .. load-NN@ua.pt come from the demo data (PDP-53): one per virtual user, because a user can
// have only one active booking or trip. Ending a trip needs a telemetry reading that says the e-bike is locked at a
// hub; the simulator publishes it at every tick (60 s by default), so the end of a trip waits for the next tick.
// That wait is not part of any SLO.
//
// Run (see docs/load-testing.md):
//   k6 run -e BASE_URL=http://localhost -e LOAD_PASSWORD=... loadtest/k6/critical-flow.js
import http from 'k6/http';
import { check, sleep, fail } from 'k6';
import { Rate, Counter } from 'k6/metrics';

const BASE_URL = (__ENV.BASE_URL || 'http://localhost').replace(/\/$/, '');
const PASSWORD = __ENV.LOAD_PASSWORD;
const VUS = parseInt(__ENV.VUS || '50', 10);
const ITERATIONS = parseInt(__ENV.ITERATIONS || '3', 10);
// how long a trip waits for the telemetry that lets it end (more than two ticks)
const END_TIMEOUT_S = parseInt(__ENV.END_TIMEOUT_SECONDS || '150', 10);
const SUMMARY_FILE = __ENV.SUMMARY_FILE || 'summary.json';

const serverErrors = new Rate('flow_server_errors');
const unfinishedTrips = new Counter('flow_unfinished_trips');

export const options = {
  scenarios: {
    critical_flow: {
      executor: 'per-vu-iterations',
      vus: VUS,
      iterations: ITERATIONS,
      maxDuration: '20m',
    },
  },
  thresholds: {
    'http_req_duration{name:bikes}': ['p(95)<300'],
    'http_req_duration{name:booking}': ['p(95)<800'],
    'http_req_duration{name:unlock}': ['p(95)<800'],
    flow_server_errors: ['rate<0.01'],
    // every step of the flow did what it should (the functional side of the load test)
    checks: ['rate>0.99'],
    flow_unfinished_trips: ['count==0'],
  },
};

const JSON_HEADERS = { 'Content-Type': 'application/json' };

function call(method, path, name, body, token, expected) {
  const headers = Object.assign({}, JSON_HEADERS);
  if (token) {
    headers.Authorization = 'Bearer ' + token;
  }
  const params = { headers, tags: { name } };
  if (expected) {
    params.responseCallback = http.expectedStatuses(...expected);
  }
  const res = http.request(method, BASE_URL + path, body ? JSON.stringify(body) : null, params);
  serverErrors.add(res.status >= 500);
  return res;
}

// setup runs once: it gives each virtual user a hub with enough available e-bikes
export function setup() {
  if (!PASSWORD) {
    fail('Set LOAD_PASSWORD to the demo password (PEDALPOINT_DEMO_PASSWORD)');
  }
  const hubs = http.get(BASE_URL + '/api/hubs', { tags: { name: 'setup' } });
  if (hubs.status !== 200) {
    fail('GET /api/hubs answered ' + hubs.status);
  }
  const free = hubs.json().map((hub) => {
    const bikes = http.get(BASE_URL + '/api/hubs/' + hub.id + '/bikes?type=E_BIKE', { tags: { name: 'setup' } });
    return { id: hub.id, name: hub.name, left: bikes.json().length };
  });
  // spread the users over the hubs, never more users at a hub than available e-bikes
  const slots = [];
  while (slots.length < VUS) {
    const candidates = free.filter((hub) => hub.left > 0);
    if (candidates.length === 0) {
      fail('Not enough available e-bikes for ' + VUS + ' virtual users: is the demo data loaded (PDP-53)?');
    }
    for (const hub of candidates) {
      if (slots.length < VUS) {
        slots.push({ hubId: hub.id, hubName: hub.name });
        hub.left -= 1;
      }
    }
  }
  return { slots };
}

let token = null;

function email() {
  return 'load-' + String(__VU).padStart(2, '0') + '@ua.pt';
}

function login() {
  const res = call('POST', '/api/auth/login', 'login', { email: email(), password: PASSWORD });
  if (!check(res, { 'login 200': (r) => r.status === 200 })) {
    fail('login of ' + email() + ' answered ' + res.status);
  }
  token = res.json().accessToken;
}

function endTrip(tripId) {
  const deadline = Date.now() + END_TIMEOUT_S * 1000;
  while (Date.now() < deadline) {
    // 409: the e-bike has not reported that it is locked at a hub yet
    const res = call('POST', '/api/trips/' + tripId + '/end', 'end', null, token, [{ min: 200, max: 299 }, 409]);
    if (res.status === 200) {
      return true;
    }
    sleep(5);
  }
  return false;
}

// a previous run that stopped half way leaves an active booking or trip, which blocks the user
function cleanUp() {
  const bookings = call('GET', '/api/bookings', 'cleanup', null, token);
  for (const booking of bookings.status === 200 ? bookings.json() : []) {
    if (booking.status === 'CONFIRMED') {
      call('DELETE', '/api/bookings/' + booking.id, 'cleanup', null, token);
    }
  }
  // GET /api/trips lists the trips of the user (US-23); where it does not exist, a trip left active is not found
  const trips = call('GET', '/api/trips', 'cleanup', null, token, [{ min: 200, max: 299 }, 405]);
  if (trips.status === 200) {
    for (const trip of trips.json()) {
      if (trip.status === 'ACTIVE') {
        endTrip(trip.id);
      }
    }
  }
}

export default function (data) {
  const slot = data.slots[(__VU - 1) % data.slots.length];
  if (token === null) {
    login();
    cleanUp();
  }

  // SLO1: the e-bikes of the hub
  const bikes = call('GET', '/api/hubs/' + slot.hubId + '/bikes?type=E_BIKE', 'bikes');
  check(bikes, { 'bikes 200': (r) => r.status === 200, 'bikes not empty': (r) => r.status === 200 && r.json().length > 0 });

  // SLO2: a booking that starts in 30 s is within the 10 minutes before the start, so it gets its e-bike at once
  const start = new Date(Date.now() + 30 * 1000);
  const end = new Date(start.getTime() + 30 * 60 * 1000);
  const booking = call('POST', '/api/bookings', 'booking', {
    hubId: slot.hubId, bikeType: 'E_BIKE', startAt: start.toISOString(), endAt: end.toISOString(),
  }, token);
  const booked = check(booking, {
    'booking 201': (r) => r.status === 201,
    'booking has an e-bike': (r) => r.status === 201 && r.json().assignedBike !== null,
  });
  if (!booked) {
    sleep(1);
    return;
  }

  // SLO2: unlock the e-bike of the booking
  const trip = call('POST', '/api/trips', 'unlock', { bikeCode: booking.json().assignedBike }, token);
  const unlocked = check(trip, { 'unlock 201': (r) => r.status === 201 });
  if (!unlocked) {
    call('DELETE', '/api/bookings/' + booking.json().id, 'cleanup', null, token);
    sleep(1);
    return;
  }

  // the trip must end, so that the e-bike is back at the hub for the next iteration and the next run
  const ended = endTrip(trip.json().id);
  check(ended, { 'trip ended': (done) => done });
  if (!ended) {
    unfinishedTrips.add(1);
  }
  sleep(1);
}

function line(data, metric, label) {
  const m = data.metrics[metric];
  if (!m) {
    return label + ': no data\n';
  }
  const v = m.values;
  const t = m.thresholds ? Object.values(m.thresholds).every((x) => x.ok) : null;
  const status = t === null ? '' : t ? '  PASS' : '  FAIL';
  if (v['p(95)'] !== undefined) {
    return label + ': p95 ' + v['p(95)'].toFixed(0) + ' ms (avg ' + v.avg.toFixed(0) + ', max ' + v.max.toFixed(0) + ')' + status + '\n';
  }
  if (m.type === 'counter') {
    return label + ': ' + v.count + status + '\n';
  }
  return label + ': ' + (v.rate * 100).toFixed(2) + ' %' + status + '\n';
}

export function handleSummary(data) {
  const text =
    '\nPedalPoint load test: ' + VUS + ' virtual users, ' + ITERATIONS + ' iterations each\n' +
    line(data, 'http_req_duration{name:bikes}', 'SLO1 GET /api/hubs/{id}/bikes') +
    line(data, 'http_req_duration{name:booking}', 'SLO2 create a booking   ') +
    line(data, 'http_req_duration{name:unlock}', 'SLO2 unlock             ') +
    line(data, 'flow_server_errors', 'SLO3 5xx responses       ') +
    line(data, 'checks', 'checks passed           ') +
    line(data, 'flow_unfinished_trips', 'trips that did not end ') + '\n';
  return { stdout: text, [SUMMARY_FILE]: JSON.stringify(data, null, 2) };
}
