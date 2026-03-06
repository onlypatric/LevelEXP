package it.patric.levelexp.core.port;

import it.patric.levelexp.api.model.LevelProfile;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfileRepositoryDefaultsTest {

    @Test
    void shouldExposeSafeDefaultMethods() {
        ProfileRepository repository = new ProfileRepository() {
            @Override
            public Optional<LevelProfile> load(UUID playerId) {
                return Optional.empty();
            }

            @Override
            public void save(LevelProfile profile) {
                // no-op for this test
            }

            @Override
            public boolean setBossBarEnabled(UUID playerId, boolean enabled) {
                return false;
            }
        };

        assertDoesNotThrow(repository::init);
        assertDoesNotThrow(repository::close);
        assertTrue(repository.ping());
        assertTrue(repository.loadAll().isEmpty());
        assertEquals("unknown", repository.backendId());
        assertFalse(repository.tryClaimProgressionKey(UUID.randomUUID(), "progress.new_biome", "plains"));
        assertEquals(0, repository.loadAdvancementSyncLevel(UUID.randomUUID()));
        assertDoesNotThrow(() -> repository.saveAdvancementSyncLevel(UUID.randomUUID(), 10));
        assertEquals(0L, repository.latestClusterChangeId());
        assertEquals(0L, repository.findClusterReplayCursor(30));
        assertEquals(0L, repository.estimateClusterLagMs(0L, "node"));
        assertTrue(repository.fetchClusterChangesAfter(0L, "node", 10).isEmpty());
        assertEquals(0L, repository.appendClusterChange(UUID.randomUUID(), "node", 0L, 1, true, "test", System.currentTimeMillis()));
    }
}
