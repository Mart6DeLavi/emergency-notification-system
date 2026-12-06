# Radius Targeting Test Results (Variant A)

Date: 2026-12-06  
Environment: production API `https://panel.sensanotify.com/api`  
Scope: current implementation only (city + exact street), no geospatial radius logic.

> This report is intentionally **not committed or pushed**.

## 1. Executive Summary

The current backend does **not** use `radiusKm` to select recipients. It filters users by:

```text
LOWER(city) = LOWER(:city)
AND LOWER(street) = LOWER(:street)
```

`radiusKm` is stored in the broadcast history and drawn on the panel map, but it has no effect on the recipient query.

Result: all six test radii (0.1, 0.5, 1, 2.5, 5, 10 km) produced the **same recipient set**. Same-street users were included regardless of distance; users on neighboring streets inside the radius were excluded; a diacritic mismatch also excluded a user at the target address.

## 2. Test Accounts

All accounts use the test password:

```text
RadiusTest!2026
```

Emails are Gmail `+` aliases. These are disposable test accounts, not production users.

| ID | Email | User ID | Address | Geocoded distance from target |
|---|---|---|---|---|
| T1 | melnychenko.vadym29+radius-t1-20261206@gmail.com | d334238f-54d3-4547-ba02-cc70f4970b3f | Opole, Mikolajczyka 14 | 0.000 km |
| T2 | melnychenko.vadym29+radius-t2-20261206@gmail.com | 641d2805-1644-4b25-b40f-c0da6384313d | Opole, Mikolajczyka 80 | 0.069 km* |
| T3 | melnychenko.vadym29+radius-t3-20261206@gmail.com | a78a43ed-6b9a-4074-aad2-8a53b290b98f | Opole, Mikolajczyka 200 | 0.069 km* |
| T4 | melnychenko.vadym29+radius-t4-20261206@gmail.com | 30fcdd26-a13f-4142-b384-97ece47c8107 | Opole, Wrocławska 12 | 2.564 km |
| T5 | melnychenko.vadym29+radius-t5-20261206@gmail.com | 0c2800ad-6c83-4f12-9d1b-a94de9944b33 | Opole, Ozimska 8 | 2.105 km |
| T6 | melnychenko.vadym29+radius-t6-20261206@gmail.com | fae0c0ce-d9d0-44e2-8552-b11455764ee2 | Opole, Krakowska 3 | 2.128 km |
| T7 | melnychenko.vadym29+radius-t7-20261206@gmail.com | 66030fb3-9872-4a24-b996-a278e8c6db8b | Opole, Mikołajczyka 14 | 0.000 km |
| T8 | melnychenko.vadym29+radius-t8-20261206@gmail.com | b5288c5a-c439-4ad1-8311-e393343ada09 | Opole, NoStreet 1 | 1.091 km |
| T9 | melnychenko.vadym29+radius-t9-20261206@gmail.com | b5422665-0d02-4744-85c9-0ea5ca7a7a54 | Wrocław, Mikolajczyka 14 | unknown** |
| T10 | melnychenko.vadym29+radius-t10-20261206@gmail.com | a83b0a36-c563-4c31-a1a1-682893d686ff | Opole, Mikolajczyka 14 | 0.000 km |

\* Nominatim returned the same coordinates for T1/T2/T3, so the street-level distance estimate is unreliable. The backend does not use these coordinates at all.

\** Geocoding T9 failed; Wrocław is outside the tested Opole radius in any case.

Test target point:

```text
Mikolajczyka 14, Opole, Poland
50.6818393, 17.9446008
```

Each test profile was created via `POST /api/v1/auth/register`, then updated to:

```json
{
  "push": true,
  "emailEnabled": false,
  "sms": false
}
```

Push was enabled so that the notification-service persisted an in-app notification for verification. No device token exists, so push delivery itself was skipped by message-delivery-service. Test Lab mode was not used because it suppresses notification persistence.

## 3. Broadcast Test Matrix

All broadcasts used:

```text
audience: LOCATION
city:     Opole
street:   Mikolajczyka
```

| Radius | Broadcast ID | Recipients | Deliveries | T1 | T2 | T3 | T4 | T5 | T6 | T7 | T8 | T9 | T10 |
|---|---:|---:|---:|:--:|:--:|:--:|:--:|:--:|:--:|:--:|:--:|:--:|:--:|
| 0.1 km | 6b14aa05d3ff38c39ea3e14a | 6 | 10 | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ | ❌ | ❌ | ✅ |
| 0.5 km | 6b14aa0bd3ff38c39ea3e151 | 6 | 10 | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ | ❌ | ❌ | ✅ |
| 1.0 km | 6b14aa0fd3ff38c39ea3e158 | 6 | 10 | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ | ❌ | ❌ | ✅ |
| 2.5 km | 6b14aa13d3ff38c39ea3e15f | 6 | 10 | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ | ❌ | ❌ | ✅ |
| 5.0 km | 6b14aa17d3ff38c39ea3e166 | 6 | 10 | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ | ❌ | ❌ | ✅ |
| 10.0 km | 6b14aa1bd3ff38c39ea3e16d | 6 | 10 | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ | ❌ | ❌ | ✅ |

The recipient set is byte-for-byte identical for every radius.

## 4. Why Recipients Count Is 6

`GET /api/v1/users/location?city=Opole&street=Mikolajczyka` returned:

1. `ios-test4` — pre-existing account at `Mikolajczyka 14`, email enabled.
2. `radius-debug-20261206@example.com` — debug account at the same street, email enabled.
3. T1, T2, T3, T10 — test accounts at `Mikolajczyka`.

The first two extra accounts explain why `recipients = 6`, while only four of the ten planned profiles (T1, T2, T3, T10) received the notification.

Because the two extra accounts have `emailEnabled = true`, the test broadcasts also generated emails to them. This is another example of current behavior: matching is purely by city + street, not by intended audience size/distance.

## 5. Expected vs Actual (Planned Profiles)

T9 is excluded because geocoding failed and its expected distance is unknown. Metrics are calculated over T1–T10 excluding T9, using haversine distances from the target point.

| Radius | Expected recipients (by distance) | Actual recipients (planned) | TP | FN | FP | Precision | Recall |
|---:|---|---|---:|---:|---:|---:|---:|
| 0.1 km | T1, T2, T3, T7, T10 | T1, T2, T3, T10 | 4 | 1 (T7) | 0 | 100% | 80.0% |
| 0.5 km | T1, T2, T3, T7, T10 | T1, T2, T3, T10 | 4 | 1 (T7) | 0 | 100% | 80.0% |
| 1.0 km | T1, T2, T3, T7, T10 | T1, T2, T3, T10 | 4 | 1 (T7) | 0 | 100% | 80.0% |
| 2.5 km | T1, T2, T3, T5, T6, T7, T8, T10 | T1, T2, T3, T10 | 4 | 4 | 0 | 100% | 50.0% |
| 5.0 km | T1, T2, T3, T4, T5, T6, T7, T8, T10 | T1, T2, T3, T10 | 4 | 5 | 0 | 100% | 44.4% |
| 10.0 km | T1, T2, T3, T4, T5, T6, T7, T8, T10 | T1, T2, T3, T10 | 4 | 5 | 0 | 100% | 44.4% |

Observed errors:

- **False negatives:** T7 is at distance 0 but excluded due to `Mikołajczyka` (ł) vs `Mikolajczyka` (l). T5/T6 are inside 2.5 km but excluded because their street differs. T8 is inside 1.1 km but excluded because its street is `NoStreet`.
- **False positives in the real world:** every same-street user is included regardless of home number or distance. The test cannot prove a far same-street user was outside a radius because the radius is not evaluated, but T2/T3 are on the same street and were included even at 0.1 km.
- **Radius sensitivity:** zero. Recipient count and IDs are identical at all radii.
- **Geocoding limitation:** T2/T3 returned the same coordinates as T1; exact house-number-level distances are therefore approximate. This does not change the conclusion because the backend ignores coordinates.

## 6. Backend Algorithm

Current flow:

```text
rescue-panel /broadcast
  → POST /api/v1/notifications/broadcast
  → NotificationService.broadcast
  → if city is present:
       UserDataServiceClient.getRecipientsByLocation(city, street)
  → user-data query:
       SELECT ... FROM user_main_data m
       JOIN user_location_data l ON ...
       WHERE LOWER(l.city) = LOWER(:city)
         AND (:street IS NULL OR LOWER(l.street) = LOWER(:street))
  → persist Notification for each matching user
  → publish NotificationDeliveryEvent to RabbitMQ
```

`radiusKm` is written to `operator_broadcasts` and used by the panel/map for display, but it is **not passed to the recipient query**.

There is no:

- latitude/longitude on user profiles;
- geocoding at registration;
- haversine calculation;
- PostGIS/geography column;
- radius filter;
- home-number matching.

## 7. Evidence

- Broadcast IDs listed in the matrix.
- Each test account's `GET /api/v1/notifications` was queried after every broadcast; only the exact broadcast title was counted.
- `GET /api/v1/users/location?city=Opole&street=Mikolajczyka` returned the six recipients above.
- Auth logs confirmed T1 registration and the `user.registered` event:
  - userId `d334238f-54d3-4547-ba02-cc70f4970b3f`;
  - registered `2026-12-06T00:18:00`;
  - `user.registered` sent at `2026-12-06T00:18:01`.
- The first registration attempt timed out client-side after 60 s, but the account was created; a direct follow-up registration completed in 0.43 s. This is a client timeout/Kafka warm-up artifact, not a targeting issue.

## 8. Conclusion

Under Variant A, radius targeting is effectively **not implemented**.

- Radius accuracy: **not applicable** — radius is ignored.
- False-negative rate for users inside the requested radius: **20–56%** depending on radius, because only same-street rows can match.
- False positives: same street at any distance is always included.
- Street spelling and diacritics materially change delivery.
- City is matched, but street is exact; `NoStreet` and different-street users are excluded even when physically inside the radius.

## 9. Recommended Next Step (Variant B)

To make radius targeting real:

1. Geocode every user's address at registration/profile update and store `latitude`/`longitude` (or a PostGIS `geography(Point, 4326)`).
2. Store the broadcast's center coordinates (from city/street geocoding) and radius.
3. Filter with `ST_DWithin` (PostGIS) or a haversine query using a spatial index.
4. Normalize/validate street names and diacritics.
5. Define behavior for users without coordinates (exclude, fallback to city/street, or notify manually).
6. Re-run this matrix with boundary tests at radius ±10 m and accept/reject based on a documented geocoding tolerance.

Suggested acceptance criteria:

- 100% of users inside the radius (within geocoding tolerance) receive the alert;
- 0 users outside radius + tolerance receive it;
- radius values are monotonic (larger radius cannot produce fewer recipients);
- p95 targeting query latency documented;
- missing-coordinate behavior is explicit.

## 10. Scope Notes

- No backend changes were made for this test run.
- No commit or push of this report.
- Test accounts remain in the system for audit/reproduction.
- Test password and emails are disposable and must not be reused for production.
