# Radius targeting and measurements

This folder documents how geographic alert targeting works in SENSA and how its accuracy was measured.

## Read in this order

1. [RADIUS_TARGETING_DIAGRAM.md](RADIUS_TARGETING_DIAGRAM.md) — visual explanation of the algorithm and examples.
2. [RADIUS_TARGETING_TEST_PLAN.md](RADIUS_TARGETING_TEST_PLAN.md) — planned Variant A and Variant B tests.
3. [RADIUS_TARGETING_TEST_RESULTS.md](RADIUS_TARGETING_TEST_RESULTS.md) — actual accounts, broadcasts, measurements and conclusions.

## How it works

1. A user registers with an address.
2. `user-data-management-service` geocodes the address through Nominatim.
3. Coordinates and a PostGIS `GEOGRAPHY(Point,4326)` value are stored in `user_location_data`.
4. An operator chooses a centre and radius in the panel.
5. The notification service asks the user-data service for recipients.
6. PostGIS selects users where:

```sql
ST_DWithin(location, centre, radius_meters)
```

7. If the centre cannot be geocoded, or no radius is supplied, the service falls back to exact `city + street` matching.

## Measured result

For `Opole / Mikolajczyka`:

| Targeting | Recipients |
|---|---:|
| exact city + street | 6 |
| 0.5 km | 7 |
| 2.5 km | 9 |
| 5 km | 10 |
| 10 km | 10 |

This confirms that the radius changes the recipient set: nearby streets and the diacritic variant `Mikołajczyka` are included once coordinates are used.

## Accuracy limits

- Nominatim address accuracy is typically tens of metres, but may return a street centroid.
- The alert centre is currently geocoded from city/street, not a manually selected building point.
- Addresses that fail geocoding are excluded from radius results until a backfill succeeds.
- The database distance is exact; the uncertainty comes from the address geocoder.

## Related documentation

- [Architecture](../02-architecture.md)
- [Server and tests](../04-server-and-tests.md)
