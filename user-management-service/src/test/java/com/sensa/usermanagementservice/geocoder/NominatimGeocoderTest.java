package com.sensa.usermanagementservice.geocoder;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NominatimGeocoderTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void parseResponse_ReturnsFirstValidResult() throws Exception {
        String json = """
                [{"lat":"52.2297","lon":"21.0122","display_name":"Warsaw, Poland"}]
                """;

        NominatimPlace[] places = objectMapper.readValue(json, NominatimPlace[].class);
        Optional<GeocodeResult> result = NominatimGeocoder.parseResponse(places);

        assertTrue(result.isPresent());
        assertEquals(52.2297, result.get().latitude(), 0.000001);
        assertEquals(21.0122, result.get().longitude(), 0.000001);
        assertEquals("Warsaw, Poland", result.get().displayName());
    }

    @Test
    void parseResponse_EmptyArrayIsEmpty() {
        assertTrue(NominatimGeocoder.parseResponse(new NominatimPlace[0]).isEmpty());
        assertTrue(NominatimGeocoder.parseResponse(null).isEmpty());
    }

    @Test
    void parseResponse_InvalidNumbersAreIgnored() {
        NominatimPlace[] places = {new NominatimPlace("not-a-number", "21.0", "Somewhere")};
        assertTrue(NominatimGeocoder.parseResponse(places).isEmpty());
    }

    @Test
    void parseResponse_OutOfRangeCoordinatesAreIgnored() {
        NominatimPlace[] places = {new NominatimPlace("123.0", "21.0", "Nowhere")};
        assertTrue(NominatimGeocoder.parseResponse(places).isEmpty());
    }

    @Test
    void buildQuery_UsesStreetHouseNumberCityCountryOrder() {
        assertEquals("Main St 12, Warsaw, Poland",
                NominatimGeocoder.buildQuery("Poland", "Warsaw", "Main St", "12"));
    }

    @Test
    void buildQuery_SkipsMissingParts() {
        assertEquals("Warsaw", NominatimGeocoder.buildQuery(null, "Warsaw", "", null));
        assertEquals("Main St, Warsaw",
                NominatimGeocoder.buildQuery(" ", "Warsaw", "Main St", null));
    }

    @Test
    void buildQuery_EmptyWhenNoAddress() {
        assertTrue(NominatimGeocoder.buildQuery(null, null, "  ", null).isBlank());
        assertFalse(NominatimGeocoder.buildQuery("Poland", "Warsaw", null, null).isBlank());
    }
}
