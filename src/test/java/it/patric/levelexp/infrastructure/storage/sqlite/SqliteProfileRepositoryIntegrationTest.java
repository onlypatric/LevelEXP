package it.patric.levelexp.infrastructure.storage.sqlite;

import it.patric.levelexp.LevelExpPlugin;
import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.core.domain.LevelCurveCalculator;
import it.patric.levelexp.core.domain.LevelStateResolver;
import it.patric.levelexp.core.port.ProfileMutationRepository;
import it.patric.levelexp.infrastructure.storage.StorageSettings;
import it.patric.levelexp.infrastructure.storage.jdbc.RetryExecutor;
import it.patric.levelexp.infrastructure.storage.jdbc.StorageExceptionTranslator;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqliteProfileRepositoryIntegrationTest {

    @TempDir
    Path tempDir;

    private LevelExpPlugin plugin;

    @BeforeEach
    void setup() {
        MockBukkit.mock();
        plugin = MockBukkit.load(LevelExpPlugin.class);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void shouldPersistAndLoadProfilesAndAwards() {
        SqliteProfileRepository repository = newRepository(tempDir.resolve("levelexp-a.db"));
        repository.init();
        assertTrue(repository.ping());

        UUID playerId = UUID.randomUUID();
        LevelProfile profile = new LevelProfile(playerId, 500L, 1, 0L, 0L, false, Set.of(2, 4));
        repository.save(profile);

        Optional<LevelProfile> loaded = repository.load(playerId);
        assertTrue(loaded.isPresent());
        assertEquals(500L, loaded.get().points());
        assertEquals(false, loaded.get().bossBarEnabled());
        assertEquals(Set.of(2, 4), loaded.get().awardedLevels());

        repository.setBossBarEnabled(playerId, true);
        assertEquals(true, repository.load(playerId).orElseThrow().bossBarEnabled());

        List<LevelProfile> all = repository.loadAll();
        assertEquals(1, all.size());
    }

    @Test
    void shouldKeepDataAfterReopenAndMigrationRerun() {
        Path file = tempDir.resolve("levelexp-b.db");
        SqliteProfileRepository first = newRepository(file);
        first.init();

        UUID playerId = UUID.randomUUID();
        first.save(new LevelProfile(playerId, 123L, 1, 0L, 0L, true, Set.of(3)));
        first.close();

        SqliteProfileRepository second = newRepository(file);
        second.init();
        Optional<LevelProfile> loaded = second.load(playerId);
        assertTrue(loaded.isPresent());
        assertEquals(123L, loaded.get().points());
        assertEquals(Set.of(3), loaded.get().awardedLevels());
    }

    @Test
    void shouldPersistProgressionClaimUniqueness() {
        SqliteProfileRepository repository = newRepository(tempDir.resolve("levelexp-claims.db"));
        repository.init();

        UUID playerId = UUID.randomUUID();
        assertTrue(repository.tryClaimProgressionKey(playerId, "progress.new_biome", "plains"));
        assertFalse(repository.tryClaimProgressionKey(playerId, "progress.new_biome", "plains"));
        assertTrue(repository.tryClaimProgressionKey(playerId, "progress.new_biome", "desert"));
    }

    @Test
    void shouldPersistAdvancementSyncMetaAndRepairMissingTable() throws Exception {
        Path file = tempDir.resolve("levelexp-meta.db");
        SqliteProfileRepository repository = newRepository(file);
        repository.init();

        UUID playerId = UUID.randomUUID();
        repository.saveAdvancementSyncLevel(playerId, 33);
        assertEquals(33, repository.loadAdvancementSyncLevel(playerId));

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
             Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE levelexp_player_meta");
        }

        repository.saveAdvancementSyncLevel(playerId, 40);
        assertEquals(40, repository.loadAdvancementSyncLevel(playerId));
    }

    @Test
    void shouldStoreAndFetchClusterChangesOnSqlite() {
        SqliteProfileRepository repository = newRepository(tempDir.resolve("levelexp-cluster.db"));
        repository.init();

        UUID playerId = UUID.randomUUID();
        LevelCurveCalculator curve = new LevelCurveCalculator(100L, 1.2D);
        LevelStateResolver resolver = new LevelStateResolver(curve, 0);
        repository.mutatePlayer(
                playerId,
                ProfileMutationRepository.MutationCommand.setPoints(150L, "sqlite-cluster", true),
                curve,
                resolver
        );

        var entries = repository.fetchClusterChangesAfter(0L, "another-node", 100);
        assertFalse(entries.isEmpty());
        assertEquals(playerId, entries.getFirst().playerId());
    }

    private SqliteProfileRepository newRepository(Path sqlitePath) {
        StorageSettings.SqliteSettings sqliteSettings = new StorageSettings.SqliteSettings(
                sqlitePath.toFile(),
                5_000L,
                "WAL",
                "NORMAL"
        );
        return new SqliteProfileRepository(
                plugin,
                sqliteSettings,
                new RetryExecutor(new StorageSettings.RetrySettings(true, 3, List.of(1L, 1L, 1L))),
                new StorageExceptionTranslator()
        );
    }
}
