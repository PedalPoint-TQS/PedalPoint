import { Link } from 'react-router';
import { getHubs } from '../api';
import { useApi } from '../useApi';

export function HubsPage() {
  const hubs = useApi(getHubs, []);

  return (
    <section aria-labelledby="hubs-heading">
      <h1 id="hubs-heading">Hubs</h1>
      {hubs.status === 'loading' && <p role="status">Loading hubs…</p>}
      {hubs.status === 'error' && (
        <p role="alert" className="error">
          Could not load the hubs.
        </p>
      )}
      {hubs.status === 'ok' && hubs.data.length === 0 && (
        <p className="empty">There are no hubs yet.</p>
      )}
      {hubs.status === 'ok' && hubs.data.length > 0 && (
        <ul id="hub-list" className="hub-list">
          {hubs.data.map((hub) => (
            <li key={hub.id} data-testid={`hub-${hub.id}`} className="card">
              <Link to={`/hubs/${hub.id}`}>{hub.name}</Link>
              {/* read as "capacity 15 docks"; only "15 docks" is shown */}
              <span className="visually-hidden"> · capacity </span>
              <span className="hub-docks">{hub.capacity} docks</span>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
