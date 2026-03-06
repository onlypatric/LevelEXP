package it.patric.levelexp.infrastructure.storage.jdbc;

import it.patric.levelexp.infrastructure.storage.StorageUnavailableException;
import java.sql.SQLException;
import java.sql.SQLTransientException;
import java.sql.SQLTransientConnectionException;
import java.util.Locale;

public class StorageExceptionTranslator {

    public boolean isTransient(Throwable throwable) {
        if (throwable instanceof StorageUnavailableException unavailableException) {
            return unavailableException.transientFailure();
        }
        Throwable cursor = throwable;
        while (cursor != null) {
            if (cursor instanceof SQLTransientException || cursor instanceof SQLTransientConnectionException) {
                return true;
            }
            if (cursor instanceof SQLException sqlException) {
                String state = sqlException.getSQLState();
                if (state != null && state.startsWith("08")) {
                    return true;
                }
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    public boolean isSchemaRelated(Throwable throwable) {
        Throwable cursor = throwable;
        while (cursor != null) {
            if (cursor instanceof SQLException sqlException) {
                String state = sqlException.getSQLState();
                if (state != null && state.startsWith("42")) {
                    return true;
                }
                String message = sqlException.getMessage();
                if (message != null && containsSchemaHint(message)) {
                    return true;
                }
            } else if (cursor instanceof StorageUnavailableException unavailableException) {
                String message = unavailableException.getMessage();
                if (message != null && containsSchemaHint(message)) {
                    return true;
                }
            } else {
                String message = cursor.getMessage();
                if (message != null && containsSchemaHint(message)) {
                    return true;
                }
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    public StorageUnavailableException translate(String backendId, String operation, Throwable throwable) {
        boolean transientFailure = isTransient(throwable);
        String message = "Storage operation failed: backend=" + backendId + " operation=" + operation;
        return new StorageUnavailableException(backendId, transientFailure, message, throwable);
    }

    private boolean containsSchemaHint(String message) {
        String normalized = message.toLowerCase(Locale.ROOT);
        return normalized.contains("no such table")
                || normalized.contains("doesn't exist")
                || normalized.contains("unknown table")
                || normalized.contains("unknown column")
                || normalized.contains("no such column")
                || normalized.contains("table")
                && normalized.contains("not found");
    }
}
