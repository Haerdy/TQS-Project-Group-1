package com.tahelaev.tahelaev.geo;

/** The address lookup service could not be reached; the request can be retried later (HTTP 503). */
public class GeocodingUnavailableException extends RuntimeException {
    public GeocodingUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
