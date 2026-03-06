package it.patric.levelexp.integration.progression;

import java.util.Locale;

public class ProgressionReasonBuilder {

    public String build(String sourceKey, String subtype) {
        String safeSource = sanitize(sourceKey);
        if (safeSource.isBlank()) {
            safeSource = "unknown_source";
        }
        String safeSubtype = sanitize(subtype);
        if (safeSubtype.isBlank()) {
            safeSubtype = "unknown";
        }
        return "hook:" + safeSource + ":" + safeSubtype;
    }

    public String sanitizeClaimKey(String rawKey) {
        String safe = sanitize(rawKey);
        return safe.isBlank() ? "unknown" : safe;
    }

    private String sanitize(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        String replaced = normalized.replaceAll("[^a-z0-9]+", "_");
        return replaced.replaceAll("^_+|_+$", "");
    }
}
