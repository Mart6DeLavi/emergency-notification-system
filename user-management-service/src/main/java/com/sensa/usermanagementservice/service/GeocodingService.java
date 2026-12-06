package com.sensa.usermanagementservice.service;

import com.sensa.usermanagementservice.geocoder.GeocodeResult;
import com.sensa.usermanagementservice.geocoder.NominatimGeocoder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;

/**
 * Persists geocoding results and keeps the PostGIS {@code location} column in
 * sync with the plain latitude/longitude columns.
 *
 * <p>The geography column is written through SQL because R2DBC has no native
 * PostGIS type mapping. Geocoding is best-effort: failures only update
 * {@code geocode_status} and never break user registration.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GeocodingService {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_OK = "OK";
    public static final String STATUS_FAILED = "FAILED";

    private final NominatimGeocoder geocoder;
    private final DatabaseClient databaseClient;

    /**
     * Geocode a freshly inserted user. Incomplete addresses stay PENDING;
     * lookup errors and misses become FAILED so the backfill job can skip them.
     */
    public Mono<Void> geocodeAfterRegistration(Long userEntityId,
                                               String country,
                                               String city,
                                               String street,
                                               String homeNumber) {
        return geocodeRow(userEntityId, country, city, street, homeNumber);
    }

    /**
     * Resolve only the centre point for a nearby query starter (city/street).
     */
    public Mono<GeocodeResult> geocodeCenter(String country, String city, String street, String homeNumber) {
        return geocoder.geocode(country, city, street, homeNumber);
    }

    /**
     * Geocode users that still have no PostGIS location. By default rows that
     * already failed are skipped, which keeps repeated runs idempotent and
     * avoids hammering Nominatim. Pass {@code retryFailed=true} to retry them.
     *
     * @return number of rows processed
     */
    public Mono<Integer> backfillMissingLocations(boolean retryFailed) {
        String sql = """
                SELECT user_entity_id, country, city, street, home_number
                FROM user_location_data
                WHERE location IS NULL
                """
                + (retryFailed ? "" : " AND (geocode_status IS NULL OR geocode_status <> 'FAILED')")
                + " ORDER BY user_entity_id";

        return databaseClient.sql(sql)
                .map((row, metadata) -> new PendingLocation(
                        row.get("user_entity_id", Long.class),
                        row.get("country", String.class),
                        row.get("city", String.class),
                        row.get("street", String.class),
                        row.get("home_number", String.class)))
                .all()
                .concatMap(pending -> geocodeRow(
                                pending.userEntityId(),
                                pending.country(),
                                pending.city(),
                                pending.street(),
                                pending.homeNumber())
                        .thenReturn(1))
                .reduce(0, Integer::sum)
                .doOnSuccess(count -> log.info("Geocoding backfill finished: processed={}, retryFailed={}",
                        count, retryFailed));
    }

    /**
     * Clear coordinates before re-geocoding an updated address so that a
     * failed lookup cannot leave a stale point in radius results.
     */
    public Mono<Void> resetLocation(Long userEntityId) {
        return databaseClient.sql("""
                        UPDATE user_location_data
                        SET latitude = NULL,
                            longitude = NULL,
                            location = NULL,
                            geocode_status = :status,
                            geocoded_at = NULL,
                            updated_at = :now
                        WHERE user_entity_id = :id
                        """)
                .bind("status", STATUS_PENDING)
                .bind("now", LocalDateTime.now())
                .bind("id", userEntityId)
                .fetch()
                .rowsUpdated()
                .then();
    }

    private Mono<Void> geocodeRow(Long userEntityId,
                                  String country,
                                  String city,
                                  String street,
                                  String homeNumber) {
        if (!hasUsableAddress(city, street)) {
            log.debug("Skipping geocoding for userEntityId={}: no city/street", userEntityId);
            return updateStatus(userEntityId, STATUS_PENDING);
        }

        return geocoder.geocode(country, city, street, homeNumber)
                .flatMap(result -> storeLocation(userEntityId, result).thenReturn(true))
                .switchIfEmpty(Mono.defer(() -> {
                    log.info("No geocoding result for userEntityId={} (city={}, street={})",
                            userEntityId, city, street);
                    return updateStatus(userEntityId, STATUS_FAILED).thenReturn(false);
                }))
                .onErrorResume(error -> {
                    log.warn("Geocoding failed for userEntityId={}: {}", userEntityId, error.toString());
                    return updateStatus(userEntityId, STATUS_FAILED).thenReturn(false);
                })
                .then();
    }

    private Mono<Void> storeLocation(Long userEntityId, GeocodeResult result) {
        LocalDateTime now = LocalDateTime.now();
        return databaseClient.sql("""
                        UPDATE user_location_data
                        SET latitude = :latitude,
                            longitude = :longitude,
                            location = ST_SetSRID(
                                    ST_MakePoint(CAST(:longitude AS double precision),
                                                 CAST(:latitude AS double precision)),
                                    4326)::geography,
                            geocode_status = :status,
                            geocoded_at = :now,
                            updated_at = :now
                        WHERE user_entity_id = :id
                        """)
                .bind("latitude", result.latitude())
                .bind("longitude", result.longitude())
                .bind("status", STATUS_OK)
                .bind("now", now)
                .bind("id", userEntityId)
                .fetch()
                .rowsUpdated()
                .doOnSuccess(updated -> log.info(
                        "Geocoded userEntityId={} lat={} lon={} (updatedRows={})",
                        userEntityId, result.latitude(), result.longitude(), updated))
                .then();
    }

    private Mono<Void> updateStatus(Long userEntityId, String status) {
        return databaseClient.sql("""
                        UPDATE user_location_data
                        SET geocode_status = :status,
                            updated_at = :now
                        WHERE user_entity_id = :id
                        """)
                .bind("status", status)
                .bind("now", LocalDateTime.now())
                .bind("id", userEntityId)
                .fetch()
                .rowsUpdated()
                .then();
    }

    private boolean hasUsableAddress(String city, String street) {
        return StringUtils.hasText(city) || StringUtils.hasText(street);
    }

    private record PendingLocation(Long userEntityId,
                                   String country,
                                   String city,
                                   String street,
                                   String homeNumber) {
    }
}
