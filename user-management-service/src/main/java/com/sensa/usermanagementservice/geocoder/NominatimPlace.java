package com.sensa.usermanagementservice.geocoder;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Subset of the Nominatim {@code /search?format=jsonv2} response. Nominatim
 * returns coordinates as strings, so both fields stay strings here and are
 * parsed into doubles by {@link NominatimGeocoder#parseResponse}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record NominatimPlace(
        @JsonProperty("lat") String lat,
        @JsonProperty("lon") String lon,
        @JsonProperty("display_name") String displayName
) {
}
