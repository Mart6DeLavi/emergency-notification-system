package com.sensa.usermanagementservice.service;

import com.sensa.usermanagementservice.data.entity.UserEntity;
import com.sensa.usermanagementservice.data.entity.UserMainDataEntity;
import com.sensa.usermanagementservice.data.entity.UserNotificationsSettingsEntity;
import com.sensa.usermanagementservice.data.repository.UserEntityRepository;
import com.sensa.usermanagementservice.data.repository.UserLocationDataRepository;
import com.sensa.usermanagementservice.data.repository.UserMainDataRepository;
import com.sensa.usermanagementservice.data.repository.UserNotificationSettingsRepository;
import com.sensa.usermanagementservice.dto.UserCreateEvent;
import com.sensa.usermanagementservice.dto.UserLocationResponse;
import com.sensa.usermanagementservice.dto.UserResponse;
import com.sensa.usermanagementservice.dto.UserUpdateRequest;
import com.sensa.usermanagementservice.exception.UserNotFoundException;
import com.sensa.usermanagementservice.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import io.r2dbc.spi.Row;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserEntityRepository userEntityRepository;
    private final UserMainDataRepository userMainDataRepository;
    private final UserLocationDataRepository userLocationDataRepository;
    private final UserNotificationSettingsRepository userNotificationSettingsRepository;
    private final UserMapper userMapper;
    private final DatabaseClient databaseClient;
    private final GeocodingService geocodingService;

    public Mono<Void> createFromKafkaEvent(UserCreateEvent event) {
        log.info("Creating user from Kafka event: userId={}", event.userId());

        LocalDateTime now = LocalDateTime.now();

        return databaseClient.sql("""
                        INSERT INTO users (user_id, created_at)
                        VALUES (:userId, :now)
                        RETURNING id
                        """)
                .bind("userId", event.userId())
                .bind("now", now)
                .map((row, metadata) -> row.get("id", Long.class))
                .one()
                .flatMap(id -> Mono.when(
                        insertMainData(id, event, now),
                        insertLocation(id, event, now),
                        insertNotificationSettings(id, now)
                ).doOnSuccess(v -> {
                    // Fire-and-forget: geocoding must never delay or fail user creation.
                    Mono.defer(() -> geocodingService.geocodeAfterRegistration(
                                    id, event.country(), event.city(), event.street(), event.homeNumber()))
                            .subscribe(
                                    ignored -> { },
                                    error -> log.warn("Geocoding after registration failed: userId={}",
                                            event.userId(), error));
                }))
                .doOnSuccess(v -> log.info("User created successfully: userId={}", event.userId()))
                .doOnError(e -> log.error("Failed to create user: userId={}", event.userId(), e))
                .then();
    }

    private Mono<Void> insertMainData(Long id, UserCreateEvent event, LocalDateTime now) {
        return databaseClient.sql("""
                        INSERT INTO user_main_data
                            (user_entity_id, first_name, last_name, email, phone_number, created_at, updated_at)
                        VALUES (:id, :firstName, :lastName, :email, :phoneNumber, :now, :now)
                        """)
                .bind("id", id)
                .bind("firstName", event.firstName())
                .bind("lastName", event.lastName())
                .bind("email", event.email())
                .bind("phoneNumber", event.phoneNumber())
                .bind("now", now)
                .then();
    }

    private Mono<Void> insertLocation(Long id, UserCreateEvent event, LocalDateTime now) {
        return databaseClient.sql("""
                        INSERT INTO user_location_data
                            (user_entity_id, country, city, street, home_number, geocode_status, created_at, updated_at)
                        VALUES (:id, :country, :city, :street, :homeNumber, 'PENDING', :now, :now)
                        """)
                .bind("id", id)
                .bind("country", event.country())
                .bind("city", event.city())
                .bind("street", event.street())
                .bind("homeNumber", event.homeNumber())
                .bind("now", now)
                .then();
    }

    private Mono<Void> insertNotificationSettings(Long id, LocalDateTime now) {
        return databaseClient.sql("""
                        INSERT INTO user_notification_settings
                            (user_entity_id, push, email_enabled, sms, created_at, updated_at)
                        VALUES (:id, TRUE, TRUE, TRUE, :now, :now)
                        """)
                .bind("id", id)
                .bind("now", now)
                .then();
    }

    public Mono<UserResponse> getByUserId(UUID userId) {
        log.info("Fetching user by userId={}", userId);

        return userEntityRepository.findByUserId(userId)
                .switchIfEmpty(Mono.error(new UserNotFoundException("User not found: " + userId)))
                .flatMap(entity -> Mono.zip(
                        Mono.just(entity),
                        userMainDataRepository.findByUserEntityId(entity.getId()),
                        userLocationDataRepository.findByUserEntityId(entity.getId()),
                        userNotificationSettingsRepository.findByUserEntityId(entity.getId())
                ))
                .map(tuple -> userMapper.toResponse(tuple.getT1(), tuple.getT2(), tuple.getT3(), tuple.getT4()))
                .doOnSuccess(response -> log.info("User fetched: userId={}", userId))
                .doOnError(e -> log.error("Failed to fetch user: userId={}", userId, e));
    }

    public Mono<UserResponse> update(UUID userId, UserUpdateRequest request) {
        log.info("Updating user: userId={}", userId);

        return userEntityRepository.findByUserId(userId)
                .switchIfEmpty(Mono.error(new UserNotFoundException("User not found: " + userId)))
                .flatMap(entity -> updateMainData(entity.getId(), request)
                        .then(updateLocation(entity.getId(), request))
                        .then(updateNotificationSettings(entity.getId(), request))
                        .then(updateUserTimestamp(entity))
                )
                .then(getByUserId(userId));
    }

    private Mono<UserMainDataEntity> updateMainData(Long userEntityId, UserUpdateRequest request) {
        return userMainDataRepository.findByUserEntityId(userEntityId)
                .flatMap(existing -> {
                    if (request.firstName() != null) existing.setFirstName(request.firstName());
                    if (request.lastName() != null) existing.setLastName(request.lastName());
                    if (request.email() != null) existing.setEmail(request.email());
                    if (request.phoneNumber() != null) existing.setPhoneNumber(request.phoneNumber());
                    if (request.deviceToken() != null) existing.setDeviceToken(request.deviceToken());
                    existing.setUpdatedAt(LocalDateTime.now());
                    return userMainDataRepository.save(existing);
                });
    }

    private Mono<Void> updateLocation(Long userEntityId, UserUpdateRequest request) {
        return userLocationDataRepository.findByUserEntityId(userEntityId)
                .flatMap(existing -> {
                    boolean addressChanged =
                            isChanged(existing.getCountry(), request.country())
                                    || isChanged(existing.getCity(), request.city())
                                    || isChanged(existing.getStreet(), request.street())
                                    || isChanged(existing.getHomeNumber(), request.homeNumber());
                    if (request.country() != null) existing.setCountry(request.country());
                    if (request.city() != null) existing.setCity(request.city());
                    if (request.street() != null) existing.setStreet(request.street());
                    if (request.homeNumber() != null) existing.setHomeNumber(request.homeNumber());
                    existing.setUpdatedAt(LocalDateTime.now());
                    return userLocationDataRepository.save(existing)
                            .flatMap(saved -> addressChanged
                                    ? geocodingService.resetLocation(saved.getUserEntityId())
                                            .then(geocodingService.geocodeAfterRegistration(
                                                    saved.getUserEntityId(),
                                                    saved.getCountry(),
                                                    saved.getCity(),
                                                    saved.getStreet(),
                                                    saved.getHomeNumber()))
                                    : Mono.<Void>empty());
                })
                .then();
    }

    private boolean isChanged(String current, String requested) {
        return requested != null && !Objects.equals(current, requested);
    }

    private Mono<UserNotificationsSettingsEntity> updateNotificationSettings(Long userEntityId, UserUpdateRequest request) {
        if (request.notificationSettings() == null) {
            return Mono.empty();
        }
        return userNotificationSettingsRepository.findByUserEntityId(userEntityId)
                .flatMap(existing -> {
                    existing.setPush(request.notificationSettings().push());
                    existing.setEmailEnabled(request.notificationSettings().emailEnabled());
                    existing.setSms(request.notificationSettings().sms());
                    existing.setUpdatedAt(LocalDateTime.now());
                    return userNotificationSettingsRepository.save(existing);
                });
    }

    private Mono<UserEntity> updateUserTimestamp(UserEntity entity) {
        entity.setUpdatedAt(LocalDateTime.now());
        return userEntityRepository.save(entity);
    }

    private static final String RECIPIENT_SELECT = """
            SELECT u.user_id,
                   m.email,
                   m.phone_number,
                   m.first_name,
                   m.last_name,
                   m.device_token,
                   n.push,
                   n.email_enabled,
                   n.sms
            FROM users u
            JOIN user_main_data m ON m.user_entity_id = u.id
            JOIN user_notification_settings n ON n.user_entity_id = u.id
            """;

    public Flux<UserLocationResponse> findUsersByLocation(String city, String street) {
        log.info("Fetching users by location: city={}, street={}", city, street);

        boolean hasStreet = street != null && !street.isBlank();
        String sql = RECIPIENT_SELECT
                + " JOIN user_location_data l ON l.user_entity_id = u.id"
                + " WHERE LOWER(l.city) = LOWER(:city)"
                + (hasStreet ? " AND LOWER(l.street) = LOWER(:street)" : "");

        var spec = databaseClient.sql(sql).bind("city", city);
        if (hasStreet) {
            spec = spec.bind("street", street);
        }
        return spec.map((row, metadata) -> mapRecipient(row)).all();
    }

    public Mono<Integer> backfillGeocoding(boolean retryFailed) {
        log.info("Starting geocoding backfill: retryFailed={}", retryFailed);
        return geocodingService.backfillMissingLocations(retryFailed);
    }

    public Flux<UserLocationResponse> findAllRecipients() {
        log.info("Fetching all notification recipients");
        return databaseClient.sql(RECIPIENT_SELECT)
                .map((row, metadata) -> mapRecipient(row))
                .all();
    }

    /**
     * Radius-based targeting. Uses the supplied coordinates directly when
     * present; otherwise geocodes the city/street centre and falls back to the
     * exact city+street lookup when geocoding is unavailable.
     */
    public Flux<UserLocationResponse> findUsersNearby(Double latitude,
                                                      Double longitude,
                                                      double radiusKm,
                                                      String city,
                                                      String street,
                                                      String country) {
        if (latitude != null && longitude != null) {
            log.info("Fetching users within radius: lat={}, lon={}, radiusKm={}",
                    latitude, longitude, radiusKm);
            return findUsersWithinRadius(latitude, longitude, radiusKm);
        }

        if (city == null || city.isBlank()) {
            log.info("Nearby lookup skipped: no coordinates and no city supplied");
            return Flux.empty();
        }

        log.info("Fetching users near city={}, street={}, radiusKm={}", city, street, radiusKm);
        return geocodingService.geocodeCenter(country, city, street, null)
                .onErrorResume(error -> {
                    log.warn("Centre geocoding failed for city={}, street={}: {}",
                            city, street, error.toString());
                    return Mono.empty();
                })
                .map(center -> findUsersWithinRadius(center.latitude(), center.longitude(), radiusKm))
                .switchIfEmpty(Mono.fromSupplier(() -> {
                    log.info("Falling back to exact city/street lookup: city={}, street={}", city, street);
                    return findUsersByLocation(city, street);
                }))
                .flatMapMany(flux -> flux);
    }

    private Flux<UserLocationResponse> findUsersWithinRadius(double latitude, double longitude, double radiusKm) {
        double radiusMeters = Math.max(0.0, radiusKm) * 1000.0;
        String sql = RECIPIENT_SELECT
                + " JOIN user_location_data l ON l.user_entity_id = u.id"
                + " WHERE l.location IS NOT NULL"
                + " AND ST_DWithin("
                + "     l.location,"
                + "     ST_SetSRID(ST_MakePoint(CAST(:longitude AS double precision),"
                + "                              CAST(:latitude AS double precision)), 4326)::geography,"
                + "     CAST(:radiusMeters AS double precision))";

        return databaseClient.sql(sql)
                .bind("latitude", latitude)
                .bind("longitude", longitude)
                .bind("radiusMeters", radiusMeters)
                .map((row, metadata) -> mapRecipient(row))
                .all();
    }

    private UserLocationResponse mapRecipient(Row row) {
        return new UserLocationResponse(
                row.get("user_id", UUID.class),
                row.get("email", String.class),
                row.get("phone_number", String.class),
                row.get("first_name", String.class),
                row.get("last_name", String.class),
                row.get("device_token", String.class),
                Boolean.TRUE.equals(row.get("push", Boolean.class)),
                Boolean.TRUE.equals(row.get("email_enabled", Boolean.class)),
                Boolean.TRUE.equals(row.get("sms", Boolean.class))
        );
    }

    public Mono<Void> delete(UUID userId) {
        log.info("Deleting user: userId={}", userId);

        return userEntityRepository.findByUserId(userId)
                .switchIfEmpty(Mono.error(new UserNotFoundException("User not found: " + userId)))
                .flatMap(entity ->
                        userNotificationSettingsRepository.deleteByUserEntityId(entity.getId())
                                .then(userLocationDataRepository.deleteByUserEntityId(entity.getId()))
                                .then(userMainDataRepository.deleteByUserEntityId(entity.getId()))
                                .then(userEntityRepository.delete(entity))
                )
                .doOnSuccess(v -> log.info("User deleted: userId={}", userId))
                .doOnError(e -> log.error("Failed to delete user: userId={}", userId, e))
                .then();
    }
}
