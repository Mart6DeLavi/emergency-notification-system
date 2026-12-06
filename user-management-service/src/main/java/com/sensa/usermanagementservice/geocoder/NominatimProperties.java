package com.sensa.usermanagementservice.geocoder;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Configuration for the Nominatim (OpenStreetMap) geocoding client.
 *
 * Nominatim usage policy requires an identifying User-Agent, a valid contact
 * address (email) and at most one request per second. The defaults below stay
 * within that policy; production deployments should override the email.
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "geocoder.nominatim")
public class NominatimProperties {

    private String url = "https://nominatim.openstreetmap.org";

    private String userAgent = "Sensa-UserDataService/1.0 (emergency notification system)";

    private String email;

    private Duration timeout = Duration.ofSeconds(5);

    private Duration cacheTtl = Duration.ofMinutes(30);

    private int cacheMaxSize = 1000;

    private Duration minInterval = Duration.ofSeconds(1);
}
