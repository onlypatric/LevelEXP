package it.patric.levelexp.integration.vanilla;

import java.util.Locale;

public class VanillaReasonBuilder {

    public String build(String eventKey, String subtype) {
        String safeEvent = sanitizeToken(eventKey);
        String safeSubtype = sanitizeToken(subtype);
        if (safeSubtype.isBlank()) {
            safeSubtype = "unknown";
        }
        return "hook:" + safeEvent + ":" + safeSubtype;
    }

    private String sanitizeToken(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        String replaced = normalized.replaceAll("[^a-z0-9]+", "_");
        return replaced.replaceAll("^_+|_+$", "");
    }
}
