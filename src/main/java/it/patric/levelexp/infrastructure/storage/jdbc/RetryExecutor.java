package it.patric.levelexp.infrastructure.storage.jdbc;

import it.patric.levelexp.infrastructure.storage.StorageSettings;
import java.util.function.Predicate;

public class RetryExecutor {

    private final StorageSettings.RetrySettings settings;

    public RetryExecutor(StorageSettings.RetrySettings settings) {
        this.settings = settings;
    }

    public <T> T execute(CheckedSupplier<T> supplier, Predicate<Throwable> retryPredicate) {
        int attempts = settings.enabled() ? settings.maxAttempts() : 1;
        Throwable last = null;

        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                return supplier.get();
            } catch (Throwable throwable) {
                last = throwable;
                boolean canRetry = settings.enabled() && attempt < attempts && retryPredicate.test(throwable);
                if (!canRetry) {
                    rethrow(throwable);
                }
                sleep(backoffForAttempt(attempt));
            }
        }

        rethrow(last == null ? new IllegalStateException("Retry execution failed without cause") : last);
        return null;
    }

    private long backoffForAttempt(int attempt) {
        int index = Math.min(attempt - 1, settings.backoffMs().size() - 1);
        return settings.backoffMs().get(index);
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Retry interrupted", ex);
        }
    }

    private void rethrow(Throwable throwable) {
        if (throwable instanceof RuntimeException runtimeException) {
            throw runtimeException;
        }
        throw new RuntimeException(throwable);
    }

    @FunctionalInterface
    public interface CheckedSupplier<T> {
        T get() throws Exception;
    }
}
