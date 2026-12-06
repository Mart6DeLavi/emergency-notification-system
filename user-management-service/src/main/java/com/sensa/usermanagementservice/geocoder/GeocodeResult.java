package com.sensa.usermanagementservice.geocoder;

/**
 * Result of resolving an address to WGS-84 coordinates.
 */
public record GeocodeResult(double latitude, double longitude, String displayName) {
}
