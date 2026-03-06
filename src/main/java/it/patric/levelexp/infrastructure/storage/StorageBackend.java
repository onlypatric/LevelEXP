package it.patric.levelexp.infrastructure.storage;

import java.util.Locale;
import java.util.Optional;

public enum StorageBackend {
    MYSQL("mysql"),
    SQLITE("sqlite");

    private final String id;

    StorageBackend(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static Optional<StorageBackend> fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (StorageBackend backend : values()) {
            if (backend.id.equals(normalized)) {
                return Optional.of(backend);
            }
        }
        return Optional.empty();
    }
}
