# Radius-based emergency notifications

How an operator chooses an area and how the backend decides who receives an alert.

## 1. High-level flow

```mermaid
flowchart TD
    A[Admin selects center + radius<br/>on the panel] --> B[api-gateway]
    B --> C[notification-service]
    C -->|GET /api/v1/users/nearby<br/>lat, lon, radiusKm| D[user-data-management-service]
    D -->|geocode center address| E[Nominatim]
    E -->|latitude, longitude| D
    D -->|ST_DWithin on geography| F[(PostgreSQL + PostGIS)]
    F -->|matching users| D
    D -->|recipient list| C
    C -->|persist notification| G[(MongoDB)]
    C -->|notification.delivery| H[RabbitMQ]
    H --> I[message-delivery-service]
    I --> J[Email / Push / SMS]
```

The backend does **not** compare street strings when a radius is provided.
It compares the distance between the alert center and each user's stored coordinates.

## 2. How a user gets coordinates

```mermaid
sequenceDiagram
    participant U as User
    participant A as authentication-service
    participant K as Kafka
    participant D as user-data-management-service
    participant N as Nominatim
    participant P as PostgreSQL / PostGIS

    U->>A: register with address
    A->>K: user.registered
    K->>D: event
    D->>N: geocode address
    N-->>D: latitude, longitude
    D->>P: INSERT geography(Point, 4326)
    Note over D,P: geocode_status = OK / FAILED
```

If geocoding fails, the user is kept in the system, but has no coordinates for radius targeting.

## 3. Example

Alert center:

```text
Opole, Mikolajczyka 14
latitude  = 50.6818393
longitude = 17.9446008
```

Users:

| User | Address | Distance from center |
|---|---|---|
| T1 | Mikolajczyka 14, Opole | 0.00 km |
| T2 | Mikolajczyka 80, Opole | ~0.07 km |
| T7 | Mikołajczyka 14, Opole | 0.00 km |
| T10 | Mikolajczyka 14, Opole | 0.00 km |
| T5 | Ozimska 8, Opole | ~2.1 km |
| T6 | Krakowska 3, Opole | ~2.1 km |
| T4 | Wrocławska 12, Opole | ~2.6 km |
| T9 | Mikolajczyka 14, Wrocław | outside / not geocoded |

### Radius 0.5 km

```mermaid
flowchart LR
    C((Alert center))
    subgraph R1[Inside 0.5 km]
        T1[T1]
        T2[T2]
        T7[T7]
        T10[T10]
    end
    C --- T1
    C --- T2
    C --- T7
    C --- T10
```

Recipients: **T1, T2, T7, T10**

### Radius 2.5 km

```mermaid
flowchart LR
    C((Alert center))
    subgraph R2[Inside 2.5 km]
        T1[T1]
        T2[T2]
        T7[T7]
        T10[T10]
        T5[T5]
        T6[T6]
    end
    C --- T1
    C --- T2
    C --- T7
    C --- T10
    C --- T5
    C --- T6
```

Recipients: **T1, T2, T7, T10, T5, T6**

### Radius 5 km

```mermaid
flowchart LR
    C((Alert center))
    subgraph R3[Inside 5 km]
        T1[T1]
        T2[T2]
        T7[T7]
        T10[T10]
        T5[T5]
        T6[T6]
        T4[T4]
    end
    C --- T1
    C --- T2
    C --- T7
    C --- T10
    C --- T5
    C --- T6
    C --- T4
```

Recipients: **T1, T2, T7, T10, T5, T6, T4**

## 4. What PostGIS executes

```sql
SELECT user_id, email, phone_number, device_token
FROM user_location_data
WHERE ST_DWithin(
    location,
    ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography,
    :radius_meters
);
```

`location` is a `GEOGRAPHY(Point, 4326)` column with a GIST index.

The radius is inclusive: `distance <= radius`.

## 5. Fallback

If the operator sends no radius, or the radius lookup fails:

```text
city = LOWER(:city)
AND street = LOWER(:street)
```

This is the old exact city/street behavior.

## 6. Accuracy

- Nominatim address geocoding: usually **50–100 m** accuracy; sometimes it returns a street centroid instead of a building.
- The alert center is currently geocoded from `street + city`; it does not use a building number or a manually selected map point.
- Users with `geocode_status = FAILED` are not included in radius targeting.
- Users with no coordinates are not included until a backfill succeeds.
- The radius itself is exact in the database; the uncertainty comes from the geocoder, not from PostGIS.

## 7. Observed test result

For `Opole / Mikolajczyka`:

| Targeting | Recipients |
|---|---|
| exact city + street | 6 |
| 0.5 km | 7 |
| 2.5 km | 9 |
| 5 km | 10 |
| 10 km | 10 |

The radius changes the recipient set: nearby streets and the diacritic variant `Mikołajczyka` are included once coordinates are used.
