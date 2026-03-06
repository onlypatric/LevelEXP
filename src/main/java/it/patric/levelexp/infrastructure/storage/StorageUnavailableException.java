package it.patric.levelexp.infrastructure.storage;

public class StorageUnavailableException extends RuntimeException {

    private final String backendId;
    private final boolean transientFailure;

    public StorageUnavailableException(String backendId, boolean transientFailure, String message, Throwable cause) {
        super(message, cause);
        this.backendId = backendId;
        this.transientFailure = transientFailure;
    }

    public StorageUnavailableException(String backendId, boolean transientFailure, String message) {
        super(message);
        this.backendId = backendId;
        this.transientFailure = transientFailure;
    }

    public String backendId() {
        return backendId;
    }

    public boolean transientFailure() {
        return transientFailure;
    }
}
