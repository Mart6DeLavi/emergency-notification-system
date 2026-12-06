# Radius Targeting Test & Fix Plan

Status: planning only. No accounts are created, no broadcasts are sent, and no backend changes are made in this step.

## 1. Purpose

Verify how accurately an operator alert is delivered to users inside a selected radius, and define the follow-up work needed to make radius targeting actually geographic.

The plan has two independent parts:

- **Variant A — test the current implementation now**
- **Variant B — implement real geospatial radius targeting later, then re-run the same tests**

---

## 2. Current implementation (Variant A baseline)

Current operator broadcast targeting:

```text
rescue-panel
  → notification-service.broadcast
  → UserDataServiceClient.getRecipientsByLocation(city, street)
  → SQL filter:
      LOWER(city) = LOWER(:city)
      AND LOWER(street) = LOWER(:street)
```

Facts:

- `radiusKm` is stored in `OperatorBroadcast` and displayed in the panel map.
- `radiusKm` is **not used** when selecting recipients.
- There are no latitude/longitude fields and no PostGIS/geospatial query.
- `homeNumber` is not used for targeting.
- Street matching is exact after `LOWER()`; Polish diacritics and typos break matching.
- `audience = ALL` with empty city/street selects all users.

Expected current behavior to prove or disprove with tests:

| Scenario | Expected current result |
|---|---|
| Same street, 20 m from target | Included |
| Same street, 5 km from target | Included (radius ignored) |
| Adjacent street, 100 m from target | Excluded (street differs) |
| Same street in another city | Excluded (city differs) |
| Street with `ł` vs `l` | Excluded (string mismatch) |
| User without street | Excluded from location targeting |
| Radius 0.1 km vs 10 km | Same recipient set |

The test is designed to quantify this behavior, not to assume it.

---

## 3. Variant A — tests to run now

### A0. Code audit

Read-only verification of:

- `NotificationService.broadcast`
- `UserDataServiceClient.getRecipientsByLocation`
- `UserLocationDataRepository` query
- notification persistence and per-user `GET /api/v1/notifications`

Record exact file/line references in the final evidence report.

### A1. Target point and geocoding

Use Opole, Poland as the test area. Initial target:

```text
Mikolajczyka 14, Opole, Poland
```

Geocode every test address with Nominatim (or another geocoder) and calculate distance to the target with the haversine formula:

```text
distance = 2R * asin(sqrt(
  sin²((lat2-lat1)/2) +
  cos(lat1) * cos(lat2) * sin²((lon2-lon1)/2)
))
```

Distances are the **expected** ground truth for comparison with the actual recipient set.

### A2. Planned test profiles

All accounts are test-only. Emails use Gmail `+alias`; passwords are generated and documented only in the evidence report, then revoked/cleaned after the exercise.

| ID | Planned email | Address | Purpose |
|---|---|---|---|
| T1 | `melnychenko.vadym29+radius-t1@gmail.com` | Mikolajczyka 14, Opole | target / inside |
| T2 | `melnychenko.vadym29+radius-t2@gmail.com` | Mikolajczyka 80, Opole | same street, farther |
| T3 | `melnychenko.vadym29+radius-t3@gmail.com` | Mikolajczyka 200, Opole | same street, far |
| T4 | `melnychenko.vadym29+radius-t4@gmail.com` | Wrocławska 12, Opole | adjacent street, close |
| T5 | `melnychenko.vadym29+radius-t5@gmail.com` | Ozimska 8, Opole | nearby street |
| T6 | `melnychenko.vadym29+radius-t6@gmail.com` | Krakowska 3, Opole | farther street |
| T7 | `melnychenko.vadym29+radius-t7@gmail.com` | Mikołajczyka 14, Opole | diacritic spelling test |
| T8 | `melnychenko.vadym29+radius-t8@gmail.com` | Opole, no street | missing street |
| T9 | `melnychenko.vadym29+radius-t9@gmail.com` | Mikolajczyka 14, Wrocław | same street, other city |
| T10 | `melnychenko.vadym29+radius-t10@gmail.com` | Mikolajczyka 14, Opole, home 14 | duplicate/home-number control |

Each profile is created through `POST /api/v1/auth/register`.

Target notification settings for testing:

```text
push = true
emailEnabled = false
sms = false
```

This keeps the run quiet: notifications are persisted for verification, but no email/SMS is sent and push has no device token.

### A3. Broadcast matrix

For each radius:

```text
0.1 km, 0.5 km, 1 km, 2.5 km, 5 km, 10 km
```

Send an operator broadcast:

```json
{
  "alertType": "OTHER",
  "title": "Radius test <case>",
  "message": "Automated radius targeting test",
  "audience": "LOCATION",
  "city": "Opole",
  "street": "Mikolajczyka",
  "radiusKm": <value>
}
```

For each account, verify `GET /api/v1/notifications` and record:

- notification exists / does not exist;
- notification id and timestamp;
- broadcast id and returned `recipients` / `deliveries`.

Do not use Test Lab test mode for this test: it deliberately suppresses notification persistence.

### A4. Edge cases

- exact street and case-insensitive street;
- Polish diacritics (`Mikołajczyka` vs `Mikolajczyka`);
- user with blank street;
- same street, different city;
- different home numbers on the same street;
- empty street and `audience = ALL` as a control;
- repeated broadcast to ensure results are deterministic.

### A5. Evidence to capture

- auth user IDs and profile addresses;
- broadcast IDs and response JSON;
- per-user notification API responses;
- notification-service logs for recipient selection;
- user-data SQL/query behavior;
- timestamps and screenshots where useful.

### A6. Metrics

For each radius:

| Metric | Definition |
|---|---|
| Expected inside | accounts with haversine distance <= radius |
| Expected outside | accounts with distance > radius |
| Actual recipients | accounts with a persisted notification |
| True positives | expected inside and notified |
| False positives | expected outside but notified |
| False negatives | expected inside but not notified |
| Precision | TP / (TP + FP) |
| Recall | TP / (TP + FN) |
| Max distance error | farthest false positive / nearest false negative |

Expected finding under the current code:

- false positives on the same street beyond the radius;
- false negatives on nearby different streets;
- identical results for every radius;
- precision/recall cannot represent a real geofence because no distance is computed.

### A7. Variant A deliverable

A Markdown report containing:

1. test goal and environment;
2. account table with login, password, address, geocoded distance;
3. test matrix and raw evidence;
4. precision/recall and error table;
5. explanation of the current algorithm;
6. conclusion and recommendation.

---

## 4. Variant B — future fix and accuracy tests

Only after Variant A confirms the baseline and the geospatial approach is approved.

### B1. Geocoding and coordinates

- geocode addresses on registration and profile update;
- cache geocoder results;
- store latitude/longitude (or PostGIS `geography(Point,4326)`);
- handle geocoding failures explicitly;
- do not silently treat unknown coordinates as inside a radius.

### B2. Spatial filtering

Preferred:

```text
user_location_data.geography
  → ST_DWithin(user_location, target_point, radius_meters)
```

Alternative for a smaller prototype:

- store `latitude`, `longitude`;
- calculate haversine in SQL or service code;
- filter by distance.

Add indexes and validate query plans.

### B3. API and panel changes

- return recipient count before sending;
- show the actual target area and radius;
- warn when an address cannot be geocoded;
- define whether city/street remains a fallback when coordinates are missing.

### B4. Migration

- add nullable coordinates;
- backfill existing users;
- keep a fallback path for missing coordinates;
- expose geocoding failures to operators.

### B5. Variant B test matrix

Repeat the same accounts and radii, then add:

- boundary tests exactly at radius ± 10/50/100 m;
- points at different bearings (north/east/south/west);
- addresses with inaccurate geocoding;
- missing coordinates;
- dense street with multiple buildings;
- radius 0 / very small radius;
- monotonicity: a larger radius must not exclude a point included by a smaller radius.

### B6. Acceptance criteria

- every geocoded user inside the radius is notified (recall 100%);
- no geocoded user outside the radius is notified beyond the agreed geocoding tolerance (default: 50 m);
- results are monotonic as radius increases;
- users with missing/invalid coordinates have a documented behavior;
- p95 targeting query latency stays within the agreed budget;
- recipient count shown in the panel matches persisted notifications.

---

## 5. Sequencing

1. **Variant A now** — audit + accounts + current-behavior tests + report.
2. Review the report and decide whether real radius targeting is required.
3. If yes: **Variant B** — geocoding, schema, query, panel, migration.
4. Re-run the same matrix and compare before/after.
5. Update the thesis and project documentation with measured results.

---

## 6. Open decisions

- Exact target point and whether to use a second city.
- Which geocoder (Nominatim, Google, Mapbox, other).
- PostGIS vs application-level haversine.
- Accepted geocoding tolerance (default 50 m).
- Behavior for users without street or coordinates.
- Whether city/street remains a fallback filter.
- Test-account retention and cleanup policy.
- Whether tests run against production or a separate environment.

## 7. Out of scope

- Email/push/SMS delivery correctness (covered separately).
- Panel visual redesign.
- Android/iOS changes.
- Production traffic during tests.
