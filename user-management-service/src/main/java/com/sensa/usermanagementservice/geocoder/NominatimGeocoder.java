package com.sensa.usermanagementservice.geocoder;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Minimal reactive client for the public Nominatim search API.
 *
 * <p>Successful and empty responses are cached in memory for a configurable
 * TTL, and requests are spaced out to respect the Nominatim usage policy
 * (no more than one request per second). Errors are never cached.
 */
@Slf4j
@Component
public class NominatimGeocoder {

    private final WebClient webClient;
    private final NominatimProperties properties;

    private final Map<String, CachedGeocode> cache = new ConcurrentHashMap<>();
    private final AtomicLong nextAllowedAtNanos = new AtomicLong(0L);

    public NominatimGeocoder(WebClient.Builder webClientBuilder, NominatimProperties properties) {
        this.webClient = webClientBuilder.build();
        this.properties = properties;
    }

    /**
     * Resolve an address to coordinates, or {@link Mono#empty()} when the
     * address is incomplete or Nominatim has no match.
     */
    public Mono<GeocodeResult> geocode(String country, String city, String street, String homeNumber) {
        String query = buildQuery(country, city, street, homeNumber);
        if (!StringUtils.hasText(query)) {
            return Mono.empty();
        }

        String cacheKey = query.toLowerCase(Locale.ROOT);
        return Mono.defer(() -> {
            Optional<GeocodeResult> cached = readCache(cacheKey);
            if (cached != null) {
                return cached.map(Mono::just).orElseGet(Mono::empty);
            }

            return throttle()
                    .then(Mono.defer(() -> request(query)))
                    .doOnNext(result -> writeCache(cacheKey, Optional.of(result)))
                    .switchIfEmpty(Mono.defer(() -> {
                        writeCache(cacheKey, Optional.empty());
                        return Mono.empty();
                    }))
                    .doOnError(error -> log.warn("Nominatim geocoding failed for query '{}': {}",
                            query, error.toString()));
        });
    }

    /**
     * Build a free-form Nominatim query from the available address parts.
     * Ordering follows the common "street houseNumber, city, country" shape.
     */
    public static String buildQuery(String country, String city, String street, String homeNumber) {
        List<String> parts = new ArrayList<>(3);
        if (StringUtils.hasText(street)) {
            String line = street.trim();
            if (StringUtils.hasText(homeNumber)) {
                line = line + " " + homeNumber.trim();
            }
            parts.add(line);
        }
        if (StringUtils.hasText(city)) {
            parts.add(city.trim());
        }
        if (StringUtils.hasText(country)) {
            parts.add(country.trim());
        }
        return String.join(", ", parts);
    }

    /**
     * Parse Nominatim's JSON array into the first valid coordinate pair.
     */
    public static Optional<GeocodeResult> parseResponse(NominatimPlace[] places) {
        if (places == null || places.length == 0 || places[0] == null) {
            return Optional.empty();
        }
        NominatimPlace place = places[0];
        if (!StringUtils.hasText(place.lat()) || !StringUtils.hasText(place.lon())) {
            return Optional.empty();
        }
        try {
            double latitude = Double.parseDouble(place.lat());
            double longitude = Double.parseDouble(place.lon());
            if (latitude < -90.0 || latitude > 90.0 || longitude < -180.0 || longitude > 180.0) {
                return Optional.empty();
            }
            return Optional.of(new GeocodeResult(latitude, longitude, place.displayName()));
        } catch (NumberFormatException error) {
            log.warn("Unparseable Nominatim coordinates: lat={}, lon={}", place.lat(), place.lon());
            return Optional.empty();
        }
    }

    private Mono<GeocodeResult> request(String query) {
        String baseUrl = stripTrailingSlash(properties.getUrl());
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(baseUrl + "/search")
                .queryParam("q", query)
                .queryParam("format", "jsonv2")
                .queryParam("limit", 1)
                .queryParam("addressdetails", 0);
        if (StringUtils.hasText(properties.getEmail())) {
            builder.queryParam("email", properties.getEmail());
        }
        URI uri = builder.build().encode().toUri();

        Duration timeout = properties.getTimeout() != null ? properties.getTimeout() : Duration.ofSeconds(5);

        return webClient.get()
                .uri(uri)
                .header(HttpHeaders.USER_AGENT, properties.getUserAgent())
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .bodyToMono(NominatimPlace[].class)
                .timeout(timeout)
                .map(NominatimGeocoder::parseResponse)
                .flatMap(result -> result.map(Mono::just).orElseGet(Mono::empty));
    }

    /**
     * Space out calls so that at most one HTTP request leaves the service per
     * configured interval. Sequential callers (e.g. the backfill job) wait
     * between requests instead of being rejected.
     */
    private Mono<Void> throttle() {
        Duration minInterval = properties.getMinInterval();
        long intervalNanos = minInterval != null ? minInterval.toNanos() : 0L;
        if (intervalNanos <= 0L) {
            return Mono.empty();
        }
        return Mono.defer(() -> {
            long now = System.nanoTime();
            long next = nextAllowedAtNanos.get();
            if (now >= next && nextAllowedAtNanos.compareAndSet(next, now + intervalNanos)) {
                return Mono.empty();
            }
            long waitNanos = Math.max(1L, next - now);
            return Mono.delay(Duration.ofNanos(waitNanos)).then(Mono.defer(this::throttle));
        });
    }

    /**
     * @return cached value when present (possibly empty), or {@code null} when
     *         there is no fresh cache entry
     */
    private Optional<GeocodeResult> readCache(String key) {
        CachedGeocode cached = cache.get(key);
        if (cached == null) {
            return null;
        }
        if (cached.expiresAtNanos() <= System.nanoTime()) {
            cache.remove(key, cached);
            return null;
        }
        return cached.result();
    }

    private void writeCache(String key, Optional<GeocodeResult> result) {
        Duration ttl = properties.getCacheTtl();
        if (ttl == null || ttl.isZero() || ttl.isNegative()) {
            return;
        }
        int maxSize = properties.getCacheMaxSize();
        if (maxSize > 0 && cache.size() >= maxSize) {
            cache.clear();
        }
        cache.put(key, new CachedGeocode(result, System.nanoTime() + ttl.toNanos()));
    }

    private static String stripTrailingSlash(String url) {
        if (url == null || url.isBlank()) {
            return "https://nominatim.openstreetmap.org";
        }
        String trimmed = url.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private record CachedGeocode(Optional<GeocodeResult> result, long expiresAtNanos) {
    }
}
