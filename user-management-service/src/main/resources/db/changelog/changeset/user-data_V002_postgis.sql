-- PostGIS support for radius-based notification targeting.
-- The service database is owned by the postgres superuser in docker-compose,
-- so the extension can be created by Liquibase on first deployment.

CREATE EXTENSION IF NOT EXISTS postgis;

ALTER TABLE user_location_data
    ADD COLUMN IF NOT EXISTS latitude DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS longitude DOUBLE PRECISION,
    ADD COLUMN IF NOT EXISTS location GEOGRAPHY(Point, 4326),
    ADD COLUMN IF NOT EXISTS geocode_status VARCHAR(20),
    ADD COLUMN IF NOT EXISTS geocoded_at TIMESTAMP;

CREATE INDEX IF NOT EXISTS idx_user_location_data_location
    ON user_location_data USING GIST (location);
