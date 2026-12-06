package com.sensa.usermanagementservice.geocoder;

import com.sensa.usermanagementservice.service.GeocodingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Optional periodic backfill for users registered before geocoding was
 * introduced. Disabled by default so test/H2 profiles never touch PostGIS;
 * enable with {@code geocoder.backfill.enabled=true}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "geocoder.backfill", name = "enabled", havingValue = "true")
public class GeocodingBackfillJob {

    private final GeocodingService geocodingService;

    @Scheduled(
            initialDelayString = "${geocoder.backfill.initial-delay-ms:600000}",
            fixedDelayString = "${geocoder.backfill.fixed-delay-ms:3600000}")
    public void backfillMissingLocations() {
        log.info("Scheduled geocoding backfill started");
        geocodingService.backfillMissingLocations(false)
                .subscribe(
                        processed -> log.info("Scheduled geocoding backfill processed {} users", processed),
                        error -> log.error("Scheduled geocoding backfill failed", error));
    }
}
