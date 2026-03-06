package it.patric.levelexp.infrastructure.storage.jdbc;

import java.sql.SQLTransientConnectionException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StorageExceptionTranslatorTest {

    @Test
    void shouldMarkTransientConnectionExceptionAsRetryable() {
        StorageExceptionTranslator translator = new StorageExceptionTranslator();
        assertTrue(translator.isTransient(new SQLTransientConnectionException("temporary")));
    }

    @Test
    void shouldMarkGenericRuntimeAsNonTransient() {
        StorageExceptionTranslator translator = new StorageExceptionTranslator();
        assertFalse(translator.isTransient(new RuntimeException("boom")));
    }
}
