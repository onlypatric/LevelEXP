package it.patric.levelexp.infrastructure.storage.jdbc;

import it.patric.levelexp.infrastructure.storage.StorageSettings;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RetryExecutorTest {

    @Test
    void shouldRetryAndSucceedOnSecondAttempt() {
        RetryExecutor executor = new RetryExecutor(new StorageSettings.RetrySettings(true, 3, List.of(1L, 1L, 1L)));
        AtomicInteger attempts = new AtomicInteger(0);

        String value = executor.execute(() -> {
            int current = attempts.incrementAndGet();
            if (current < 2) {
                throw new RuntimeException("temporary");
            }
            return "ok";
        }, throwable -> true);

        assertEquals("ok", value);
        assertEquals(2, attempts.get());
    }

    @Test
    void shouldFailAfterMaxAttempts() {
        RetryExecutor executor = new RetryExecutor(new StorageSettings.RetrySettings(true, 3, List.of(1L, 1L, 1L)));
        AtomicInteger attempts = new AtomicInteger(0);

        assertThrows(RuntimeException.class, () -> executor.execute(() -> {
            attempts.incrementAndGet();
            throw new RuntimeException("always");
        }, throwable -> true));

        assertEquals(3, attempts.get());
    }
}
