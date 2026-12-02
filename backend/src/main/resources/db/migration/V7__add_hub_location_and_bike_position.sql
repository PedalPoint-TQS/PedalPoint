-- US-07 (PDP-38): hub location, to suggest the nearest hub with free docks (R9).
ALTER TABLE hub ADD COLUMN latitude  DOUBLE PRECISION CHECK (latitude BETWEEN -90 AND 90);
ALTER TABLE hub ADD COLUMN longitude DOUBLE PRECISION CHECK (longitude BETWEEN -180 AND 180);

UPDATE hub SET latitude = 40.6280, longitude = -8.6550 WHERE name = 'Residências';
UPDATE hub SET latitude = 40.6320, longitude = -8.6595 WHERE name = 'Biblioteca';
UPDATE hub SET latitude = 40.6305, longitude = -8.6575 WHERE name = 'Departamento de Informática';

-- Where the e-bike says it is, from its last telemetry reading. Unlike hub_id (where the e-bike is parked),
-- it is also kept during a trip, so the trip can end only when the e-bike is locked at a hub (R9).
ALTER TABLE bike ADD COLUMN reported_hub_id BIGINT REFERENCES hub (id);
ALTER TABLE bike ADD COLUMN lock_state      VARCHAR(20);
