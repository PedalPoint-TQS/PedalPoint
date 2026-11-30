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
      {hubs.status === 'ok' && hubs.data.length === 0 && <p>There are no hubs yet.</p>}
      {hubs.status === 'ok' && hubs.data.length > 0 && (
        <ul id="hub-list" className="hub-list">
          {hubs.data.map((hub) => (
            <li key={hub.id} data-testid={`hub-${hub.id}`}>
              <Link to={`/hubs/${hub.id}`}>{hub.name}</Link>
              <span className="muted"> · capacity {hub.capacity}</span>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
