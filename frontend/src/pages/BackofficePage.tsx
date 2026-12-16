import { useState, type FormEvent } from 'react';
import {
  ApiError,
  errorMessage,
  getHubs,
  getKpis,
  getMetrics,
  getUsageRules,
  updateHubCapacity,
  updateUsageRules,
  type Hub,
  type Kpis,
  type UsageRules,
} from '../api';
import { useAuth } from '../auth';
import { formatDay, formatPercent, localDate } from '../format';
import { canManageService } from '../roles';
import { useApi, useApiAction, type Load } from '../useApi';

const NO_ACCESS = 'You do not have access to this page';
const NOT_AVAILABLE = 'Not available yet';
const NO_DATA = 'No data';
const WHOLE_NUMBERS = 'Enter a whole number for every rule';
const WHOLE_CAPACITY = 'Enter the capacity as a whole number';
const DATES_REQUIRED = 'Choose the first and the last day';
const RULES_FAILED = 'Could not save the rules. Please try again.';
const CAPACITY_FAILED = 'Could not change the capacity. Please try again.';
/** Days of the default period of the KPIs, today included. */
const DEFAULT_DAYS = 7;

const RULE_FIELDS: { key: keyof UsageRules; label: string }[] = [
  { key: 'maxTripDurationMinutes', label: 'Maximum trip duration (minutes)' },
  { key: 'maxBookingAdvanceDays', label: 'Bookings up to (days ahead)' },
  { key: 'bookingGraceMinutes', label: 'Time to pick up a booked e-bike (minutes)' },
  { key: 'minBatteryToUse', label: 'Minimum battery to use an e-bike (%)' },
  { key: 'maxActiveBookings', label: 'Active bookings or trips per user' },
];

/**
 * The message of a section that could not load: an endpoint that does not exist yet (404), a role
 * that changed since the login (403), or any other failure.
 */
function loadError(load: Extract<Load<unknown>, { status: 'error' }>, generic: string): string {
  if (load.httpStatus === 404) return NOT_AVAILABLE;
  if (load.httpStatus === 403) return NO_ACCESS;
  return generic;
}

/** The message of a failed save: 404 (endpoint not there yet), 403, else the backend's 400/409 detail. */
function saveError(e: unknown, generic: string): string {
  if (e instanceof ApiError && e.status === 404) return NOT_AVAILABLE;
  if (e instanceof ApiError && e.status === 403) return NO_ACCESS;
  return errorMessage(e, generic);
}

/** "Not available yet" (404) is a neutral note, not an error: the endpoint is planned (PDP-465, PDP-477). */
function messageClass(httpStatus: number | undefined): string {
  return httpStatus === 404 ? 'note' : 'error';
}

/** The same for the message of a failed save, which may start with the hub name. */
function saveMessageClass(text: string): string {
  return text.endsWith(NOT_AVAILABLE) ? 'note' : 'error';
}

type RuleTexts = Record<keyof UsageRules, string>;

/** The rules as the texts of the form fields. */
function ruleTexts(rules: UsageRules): RuleTexts {
  return Object.fromEntries(RULE_FIELDS.map(({ key }) => [key, String(rules[key])])) as RuleTexts;
}

function isWholeNumber(value: string): boolean {
  return value.trim() !== '' && Number.isInteger(Number(value));
}

/**
 * Backoffice of the university manager (PDP-461): the rules of use, the capacity of the hubs, the
 * KPIs and the technical metrics. Each section loads and fails on its own.
 */
export function BackofficePage() {
  const { roles } = useAuth();
  return (
    <section aria-labelledby="backoffice-heading" className="backoffice-page">
      <h1 id="backoffice-heading">Backoffice</h1>
      {canManageService(roles) ? (
        <>
          <UsageRulesSection />
          <HubCapacitySection />
          <KpiSection />
          <MetricsSection />
        </>
      ) : (
        <p id="no-access" role="alert" className="error">
          {NO_ACCESS}
        </p>
      )}
    </section>
  );
}

function UsageRulesSection() {
  const rules = useApi(getUsageRules, []);
  return (
    <section className="card" aria-labelledby="rules-heading" id="usage-rules">
      <h2 id="rules-heading">Rules of use</h2>
      {rules.status === 'loading' && <p role="status">Loading the rules…</p>}
      {rules.status === 'error' && (
        <p role="alert" className={messageClass(rules.httpStatus)}>
          {loadError(rules, 'Could not load the rules.')}
        </p>
      )}
      {rules.status === 'ok' && <UsageRulesForm initial={rules.data} />}
    </section>
  );
}

function UsageRulesForm({ initial }: { initial: UsageRules }) {
  const run = useApiAction();
  const [values, setValues] = useState(() => ruleTexts(initial));
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setMessage(null);
    if (!RULE_FIELDS.every(({ key }) => isWholeNumber(values[key]))) {
      setError(WHOLE_NUMBERS);
      return;
    }
    setError(null);
    setSaving(true);
    try {
      const rules = Object.fromEntries(
        RULE_FIELDS.map(({ key }) => [key, Number(values[key])]),
      ) as unknown as UsageRules;
      const saved = await run((token) => updateUsageRules(rules, token));
      setValues(ruleTexts(saved));
      setMessage('Rules saved. They apply to new bookings and trips.');
    } catch (e) {
      setError(saveError(e, RULES_FAILED));
    } finally {
      setSaving(false);
    }
  }

  return (
    <form id="rules-form" aria-labelledby="rules-legend" onSubmit={handleSubmit} noValidate>
      <fieldset>
        <legend id="rules-legend" className="visually-hidden">
          Rules in force
        </legend>
        {RULE_FIELDS.map(({ key, label }) => (
          <div key={key} className="field">
            <label htmlFor={`rule-${key}`}>{label}</label>
            <input
              id={`rule-${key}`}
              type="number"
              inputMode="numeric"
              required
              value={values[key]}
              onChange={(e) => setValues((v) => ({ ...v, [key]: e.target.value }))}
            />
          </div>
        ))}
      </fieldset>
      {error && (
        <p id="rules-error" role="alert" className={saveMessageClass(error)}>
          {error}
        </p>
      )}
      {message && (
        <p id="rules-message" role="status" className="success">
          {message}
        </p>
      )}
      <button type="submit" id="rules-submit" disabled={saving}>
        Save the rules
      </button>
    </form>
  );
}

function HubCapacitySection() {
  const hubs = useApi(getHubs, []);
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  return (
    <section className="card" aria-labelledby="capacity-heading" id="hub-capacity">
      <h2 id="capacity-heading">Capacity of the hubs</h2>
      {hubs.status === 'loading' && <p role="status">Loading the hubs…</p>}
      {hubs.status === 'error' && (
        <p role="alert" className={messageClass(hubs.httpStatus)}>
          {loadError(hubs, 'Could not load the hubs.')}
        </p>
      )}
      {error && (
        <p id="capacity-error" role="alert" className={saveMessageClass(error)}>
          {error}
        </p>
      )}
      {message && (
        <p id="capacity-message" role="status" className="success">
          {message}
        </p>
      )}
      {hubs.status === 'ok' && (
        <div className="table-scroll" tabIndex={0}>
          <table id="capacity-table" aria-labelledby="capacity-heading">
            <thead>
              <tr>
                <th scope="col">Hub</th>
                <th scope="col">Docks</th>
                <th scope="col">Action</th>
              </tr>
            </thead>
            <tbody>
              {hubs.data.map((hub) => (
                <HubCapacityRow
                  key={hub.id}
                  hub={hub}
                  onSaved={(text) => {
                    setError(null);
                    setMessage(text);
                  }}
                  onFailed={(text) => {
                    setMessage(null);
                    setError(text);
                  }}
                />
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}

function HubCapacityRow({
  hub,
  onSaved,
  onFailed,
}: {
  hub: Hub;
  onSaved: (message: string) => void;
  onFailed: (message: string) => void;
}) {
  const run = useApiAction();
  const [capacity, setCapacity] = useState(String(hub.capacity));
  const [saving, setSaving] = useState(false);
  const inputId = `capacity-${hub.id}`;

  async function save() {
    if (!isWholeNumber(capacity)) {
      onFailed(`${hub.name}: ${WHOLE_CAPACITY}`);
      return;
    }
    setSaving(true);
    try {
      const saved = await run((token) => updateHubCapacity(hub.id, Number(capacity), token));
      setCapacity(String(saved.capacity));
      onSaved(`${saved.name} now has ${saved.capacity} docks.`);
    } catch (e) {
      // the backend's reason may not name the hub (e.g. "Capacity must be greater than 0")
      onFailed(`${hub.name}: ${saveError(e, CAPACITY_FAILED)}`);
    } finally {
      setSaving(false);
    }
  }

  return (
    <tr data-testid={`capacity-row-${hub.id}`}>
      <th scope="row">
        <label htmlFor={inputId}>{hub.name}</label>
      </th>
      <td>
        <input
          id={inputId}
          type="number"
          inputMode="numeric"
          min={1}
          value={capacity}
          onChange={(e) => setCapacity(e.target.value)}
        />
      </td>
      <td>
        <button
          type="button"
          aria-label={`Save the capacity of ${hub.name}`}
          disabled={saving}
          onClick={save}
        >
          Save
        </button>
      </td>
    </tr>
  );
}

/** The last {@link DEFAULT_DAYS} days, today included, as local dates. */
function defaultPeriod(): { from: string; to: string } {
  const today = new Date();
  const first = new Date(today);
  first.setDate(today.getDate() - (DEFAULT_DAYS - 1));
  return { from: localDate(first), to: localDate(today) };
}

function KpiSection() {
  // the dates being edited, and the period shown (changed by "Show")
  const [dates, setDates] = useState(defaultPeriod);
  const [period, setPeriod] = useState(dates);
  const [inputError, setInputError] = useState<string | null>(null);
  const kpis = useApi((token) => getKpis(period.from, period.to, token), [period.from, period.to]);

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!dates.from || !dates.to) {
      setInputError(DATES_REQUIRED);
      return;
    }
    setInputError(null);
    setPeriod(dates);
  }

  return (
    <section className="card" aria-labelledby="kpi-heading" id="kpis">
      <h2 id="kpi-heading">KPIs</h2>
      <form id="kpi-period" aria-labelledby="kpi-legend" onSubmit={handleSubmit} noValidate>
        <fieldset className="fields-row">
          <legend id="kpi-legend" className="visually-hidden">
            Period
          </legend>
          <div className="field">
            <label htmlFor="kpi-from">First day</label>
            <input
              id="kpi-from"
              type="date"
              required
              value={dates.from}
              onChange={(e) => setDates((d) => ({ ...d, from: e.target.value }))}
            />
          </div>
          <div className="field">
            <label htmlFor="kpi-to">Last day</label>
            <input
              id="kpi-to"
              type="date"
              required
              value={dates.to}
              onChange={(e) => setDates((d) => ({ ...d, to: e.target.value }))}
            />
          </div>
        </fieldset>
        {inputError && (
          <p id="kpi-input-error" role="alert" className="error">
            {inputError}
          </p>
        )}
        <button type="submit" id="kpi-submit">
          Show
        </button>
      </form>

      {kpis.status === 'loading' && <p role="status">Loading the KPIs…</p>}
      {kpis.status === 'error' && (
        <p id="kpi-error" role="alert" className={messageClass(kpis.httpStatus)}>
          {kpis.httpStatus === 400 && kpis.detail
            ? kpis.detail
            : loadError(kpis, 'Could not load the KPIs.')}
        </p>
      )}
      {kpis.status === 'ok' && <KpiValues kpis={kpis.data} />}
    </section>
  );
}

function KpiValues({ kpis }: { kpis: Kpis }) {
  const availability = kpis.availabilityRate;
  const belowTarget = availability !== null && availability < kpis.availabilityTarget;
  // the longest bar is the busiest day; at least 1, so a period without trips has empty bars
  const mostTrips = Math.max(1, ...kpis.tripsPerDay.map((day) => day.count));
  return (
    <>
      <dl id="kpi-values" className="stat-tiles">
        <div className="stat">
          <dt>Utilization</dt>
          <dd data-testid="kpi-utilization">
            {kpis.utilizationRate === null ? NO_DATA : formatPercent(kpis.utilizationRate)}
          </dd>
        </div>
        <div className={belowTarget ? 'stat stat-warning' : 'stat'}>
          <dt>Availability</dt>
          <dd data-testid="kpi-availability" className={belowTarget ? 'below-target' : undefined}>
            {availability === null ? NO_DATA : formatPercent(availability)}{' '}
            <span className="muted">(target {formatPercent(kpis.availabilityTarget)})</span>
            {belowTarget && (
              <>
                {' '}
                <span className="badge badge-warning">Below the target</span>
              </>
            )}
          </dd>
        </div>
        <div className="stat">
          <dt>Mean time to repair</dt>
          <dd data-testid="kpi-mttr">
            {kpis.meanTimeToRepairHours === null
              ? NO_DATA
              : `${kpis.meanTimeToRepairHours.toFixed(1)} h`}
          </dd>
        </div>
      </dl>
      {kpis.tripsPerDay.length === 0 ? (
        <p id="no-trip-days" className="empty">
          {NO_DATA}
        </p>
      ) : (
        <div className="table-scroll table-narrow" tabIndex={0}>
          <table id="trips-per-day" className="trips-table">
            <caption>Trips per day</caption>
            <thead>
              <tr>
                <th scope="col">Day</th>
                <th scope="col">Trips</th>
              </tr>
            </thead>
            <tbody>
              {kpis.tripsPerDay.map((day) => (
                <tr key={day.date} data-testid={`trips-${day.date}`}>
                  <th scope="row">{formatDay(day.date)}</th>
                  <td>
                    <span className="day-count">{day.count}</span>
                    <span className="day-bar" aria-hidden="true">
                      <span style={{ width: `${(day.count / mostTrips) * 100}%` }} />
                    </span>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </>
  );
}

function MetricsSection() {
  const metrics = useApi(getMetrics, []);
  return (
    <section className="card" aria-labelledby="metrics-heading" id="metrics">
      <h2 id="metrics-heading">Technical metrics</h2>
      {metrics.status === 'loading' && <p role="status">Loading the metrics…</p>}
      {metrics.status === 'error' && (
        <p role="alert" className={messageClass(metrics.httpStatus)}>
          {loadError(metrics, 'Could not load the metrics.')}
        </p>
      )}
      {metrics.status === 'ok' && (
        <dl id="metric-values" className="stat-tiles">
          <div className="stat">
            <dt>API latency (95th percentile)</dt>
            <dd data-testid="metric-latency">
              {metrics.data.apiLatencyP95Ms === null
                ? NO_DATA
                : `${Math.round(metrics.data.apiLatencyP95Ms)} ms`}
            </dd>
          </div>
          <div className="stat">
            <dt>API error rate</dt>
            <dd data-testid="metric-error-rate">
              {metrics.data.errorRate === null ? NO_DATA : formatPercent(metrics.data.errorRate)}
            </dd>
          </div>
          <div className="stat">
            <dt>Telemetry delay (95th percentile)</dt>
            <dd data-testid="metric-telemetry-lag">
              {metrics.data.telemetryLagP95Seconds === null
                ? NO_DATA
                : `${metrics.data.telemetryLagP95Seconds.toFixed(1)} s`}
            </dd>
          </div>
        </dl>
      )}
    </section>
  );
}
