package com.sensa.notificationservice.client;

import com.sensa.notificationservice.dto.kafka.UserLocationResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.Arrays;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class UserDataServiceClient {

    private final RestTemplate restTemplate;

    @Value("${services.user-data-management-service.url}")
    private String userDataServiceUrl;

    /**
     * Resolve recipients for a targeted broadcast.
     *
     * <p>When a positive radius is supplied the user-data service is asked for
     * a radius lookup, letting it geocode the city/street centre. Exact
     * city+street targeting is kept as the fallback both for requests without
     * a radius and for radius requests that fail unexpectedly.
     */
    public List<UserLocationResponse> getRecipientsByLocation(String city, String street, Double radiusKm) {
        boolean radiusTargeted = radiusKm != null && radiusKm > 0
                && StringUtils.hasText(city);
        if (radiusTargeted) {
            try {
                return fetchNearby(city, street, radiusKm);
            } catch (RestClientException error) {
                log.warn("Radius lookup failed (city={}, street={}, radiusKm={}); "
                                + "falling back to exact street lookup: {}",
                        city, street, radiusKm, error.getMessage());
            }
        }
        return fetchByLocation(city, street);
    }

    /**
     * Backwards-compatible overload for callers that target an exact street.
     */
    public List<UserLocationResponse> getRecipientsByLocation(String city, String street) {
        return getRecipientsByLocation(city, street, null);
    }

    public List<UserLocationResponse> getAllRecipients() {
        return fetch(baseUrl() + "/api/v1/users/recipients");
    }

    private List<UserLocationResponse> fetchNearby(String city, String street, double radiusKm) {
        UriComponentsBuilder builder = UriComponentsBuilder
                .fromUriString(baseUrl() + "/api/v1/users/nearby")
                .queryParam("radiusKm", radiusKm)
                .queryParam("city", city);
        if (StringUtils.hasText(street)) {
            builder.queryParam("street", street);
        }
        URI uri = builder.build().encode().toUri();
        log.info("Requesting radius-targeted recipients: {}", uri);
        return fetch(uri);
    }

    private List<UserLocationResponse> fetchByLocation(String city, String street) {
        UriComponentsBuilder builder = UriComponentsBuilder
                .fromUriString(baseUrl() + "/api/v1/users/location")
                .queryParam("city", city);
        if (StringUtils.hasText(street)) {
            builder.queryParam("street", street);
        }
        URI uri = builder.build().encode().toUri();
        log.info("Requesting exact location recipients: {}", uri);
        return fetch(uri);
    }

    private List<UserLocationResponse> fetch(String url) {
        return fetch(URI.create(url));
    }

    private List<UserLocationResponse> fetch(URI uri) {
        ResponseEntity<UserLocationResponse[]> response =
                restTemplate.getForEntity(uri, UserLocationResponse[].class);
        UserLocationResponse[] body = response.getBody();
        return body == null ? List.of() : Arrays.asList(body);
    }

    private String baseUrl() {
        String url = userDataServiceUrl != null ? userDataServiceUrl.trim() : "";
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }
}
