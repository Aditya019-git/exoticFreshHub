package com.exoticfresh.identity;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts latitude/longitude from common Google Maps links (e.g., @18.5204,73.8567 or ?q=18.52,73.85 or !3d18.52!4d73.85).
 */
public final class GoogleMapsLinkParser {

    private static final Pattern AT_PATTERN = Pattern.compile("@(-?\\d+\\.\\d+),(-?\\d+\\.\\d+)");
    private static final Pattern QUERY_PATTERN = Pattern.compile("[?&](?:q|ll|destination)=(-?\\d+\\.\\d+),(-?\\d+\\.\\d+)");
    private static final Pattern BANG_PATTERN = Pattern.compile("!3d(-?\\d+\\.\\d+)!4d(-?\\d+\\.\\d+)");

    private GoogleMapsLinkParser() {}

    public static Optional<double[]> extractLatLng(String link) {
        if (link == null || link.isBlank()) return Optional.empty();
        for (Pattern p : new Pattern[]{AT_PATTERN, QUERY_PATTERN, BANG_PATTERN}) {
            Matcher m = p.matcher(link.trim());
            if (m.find()) {
                try {
                    double lat = Double.parseDouble(m.group(1));
                    double lng = Double.parseDouble(m.group(2));
                    if (lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180) {
                        return Optional.of(new double[]{lat, lng});
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return Optional.empty();
    }
}
