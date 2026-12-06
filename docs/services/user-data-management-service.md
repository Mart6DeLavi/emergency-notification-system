# user-data-management-service

## Role

Stores user profiles, addresses and notification preferences. It also answers recipient queries for the notification service, including city/street matching and PostGIS radius search.

The service directory is `user-management-service/`, but the Spring application name is `user-data-management-service`.

## Technology

| Item | Value |
|---|---|
| Language | Java 21 |
| Framework | Spring WebFlux + R2DBC |
| Port | `8000` |
| Database | PostgreSQL `Sensa_User_Data_Management_Service` |
| Geospatial | PostGIS `geography(Point,4326)` + GIST index |
| Geocoder | Nominatim |
| Kafka | Consumer `user.registered` |
| Cache | Redis configured |

## Data model

Main tables:

- `users` — internal id, userId UUID;
- `user_main_data` — first/last name, email, phone, device token;
- `user_location_data` — country, city, street, home number, latitude, longitude, geography point, geocode status;
- `user_notification_settings` — push, emailEnabled, sms.

The API exposes a combined user profile and a lightweight recipient projection.

## API

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/v1/users/{userId}` | Full profile |
| `PATCH` | `/api/v1/users/{userId}` | Partial profile/address/settings update |
| `DELETE` | `/api/v1/users/{userId}` | Delete profile |
| `GET` | `/api/v1/users/location?city=&street=` | Exact city/street recipients |
| `GET` | `/api/v1/users/nearby?lat=&lon=&radiusKm=&city=&street=&country=` | Radius recipients |
| `GET` | `/api/v1/users/recipients` | All users for an “all users” broadcast |
| `POST` | `/api/v1/users/geocode/backfill?retryFailed=` | Backfill missing coordinates |

`UserLocationResponse`:

```json
{
  "userId": "uuid",
  "email": "user@example.com",
  "phoneNumber": "+48...",
  "firstName": "Jan",
  "lastName": "Kowalski",
  "deviceToken": "...",
  "push": true,
  "emailEnabled": true,
  "sms": false
}
```

## Radius logic

If `lat` and `lon` are provided, the service queries:

```sql
ST_DWithin(
  location,
  ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography,
  :radius_meters
)
```

If only `city`/`street` are provided, it geocodes the centre and uses the radius query. If geocoding fails, it falls back to exact `LOWER(city)` + `LOWER(street)`.

## Events

Consumes `user.registered` from Kafka and creates the four table rows. After insert it starts geocoding asynchronously; a failed lookup is stored as `FAILED` and does not fail registration.

## Interactions

- ← Kafka: `user.registered`.
- ← Notification service: `/location`, `/nearby`, `/recipients`.
- → Nominatim: address geocoding.
- → PostgreSQL/PostGIS: all reads/writes.
- No direct calls to notification or filesystem services.
