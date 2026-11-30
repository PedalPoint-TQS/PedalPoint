import { Link, useParams } from 'react-router';
import { getAvailableBikes, getHubs } from '../api';
import { groupByType, typeLabel } from '../bikes';
import { useApi } from '../useApi';

export function HubBikesPage() {
  const { hubId = '' } = useParams();
  // the bikes endpoint does not return the hub, so the name comes from the hub list
  const hubs = useApi(getHubs, []);
  const bikes = useApi((token) => getAvailableBikes(hubId, token), [hubId]);

  const hubName =
    hubs.status === 'ok' ? hubs.data.find((h) => String(h.id) === hubId)?.name : undefined;

  return (
    <section aria-labelledby="hub-heading">
      <p>
        <Link to="/hubs" id="back-to-hubs">
          ← All hubs
        </Link>
      </p>
      <h1 id="hub-heading">{hubName ?? `Hub ${hubId}`}</h1>
      {bikes.status === 'loading' && <p role="status">Loading e-bikes…</p>}
      {bikes.status === 'error' && (
        <p role="alert" className="error">
          {bikes.httpStatus === 404 ? 'This hub does not exist.' : 'Could not load the e-bikes.'}
        </p>
      )}
      {bikes.status === 'ok' && bikes.data.length === 0 && (
        <p id="no-bikes">No e-bikes are available at this hub right now.</p>
      )}
      {bikes.status === 'ok' &&
        groupByType(bikes.data).map(([type, group]) => (
          <section key={type} aria-labelledby={`type-${type}`} data-testid={`bike-group-${type}`}>
            <h2 id={`type-${type}`}>
              {typeLabel(type)} ({group.length})
            </h2>
            <ul className="bike-list">
              {group.map((bike) => (
                <li key={bike.id} data-testid={`bike-${bike.code}`}>
                  <strong>{bike.code}</strong> · battery {bike.batteryLevel}%
                </li>
              ))}
            </ul>
          </section>
        ))}
    </section>
  );
}
