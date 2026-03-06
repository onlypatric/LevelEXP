package it.patric.levelexp.infrastructure.storage.mysql;

import it.patric.levelexp.LevelExpPlugin;
import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.core.domain.LevelCurveCalculator;
import it.patric.levelexp.core.domain.LevelStateResolver;
import it.patric.levelexp.core.port.ProfileMutationRepository;
import it.patric.levelexp.infrastructure.storage.StorageSettings;
import it.patric.levelexp.infrastructure.storage.jdbc.RetryExecutor;
import it.patric.levelexp.infrastructure.storage.jdbc.StorageExceptionTranslator;
import java.io.IOException;
import java.net.ServerSocket;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("mysql")
class MySqlProfileRepositoryTestcontainersTest {

    private static final String MYSQL_IMAGE = "mysql:8.4.3";
    private static final String MYSQL_DB = "levelexp";
    private static final String MYSQL_USER = "test";
    private static final String MYSQL_PASSWORD = "test";
    private static final String MYSQL_ROOT_PASSWORD = "test";

    private static String containerName;
    private static int mappedPort;

    private LevelExpPlugin plugin;

    @BeforeAll
    static void beforeAll() throws Exception {
        mappedPort = findFreePort();
        containerName = "levelexp-it-mysql-" + UUID.randomUUID().toString().substring(0, 8);

        CommandResult run = exec(List.of(
                "docker", "run", "-d",
                "--name", containerName,
                "-e", "MYSQL_ROOT_PASSWORD=" + MYSQL_ROOT_PASSWORD,
                "-e", "MYSQL_DATABASE=" + MYSQL_DB,
                "-e", "MYSQL_USER=" + MYSQL_USER,
                "-e", "MYSQL_PASSWORD=" + MYSQL_PASSWORD,
                "-p", mappedPort + ":3306",
                MYSQL_IMAGE
        ));
        if (run.exitCode != 0) {
            throw new IllegalStateException("Unable to start MySQL test container: " + run.stderr);
        }

        waitUntilReady();
    }

    @AfterAll
    static void afterAll() {
        if (containerName == null || containerName.isBlank()) {
            return;
        }
        exec(List.of("docker", "rm", "-f", containerName));
    }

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
    void shouldRoundtripProfileOnMysql() {
        StorageSettings.MysqlSettings mysqlSettings = new StorageSettings.MysqlSettings(
                "127.0.0.1",
                mappedPort,
                MYSQL_DB,
                MYSQL_USER,
                MYSQL_PASSWORD,
                false,
                4,
                1,
                3000L,
                60_000L,
                300_000L
        );

        MySqlProfileRepository repository = new MySqlProfileRepository(
                plugin,
                mysqlSettings,
                new RetryExecutor(new StorageSettings.RetrySettings(true, 3, List.of(1L, 1L, 1L))),
                new StorageExceptionTranslator()
        );

        repository.init();
        assertTrue(repository.ping());

        UUID playerId = UUID.randomUUID();
        repository.save(new LevelProfile(playerId, 777L, 1, 0L, 0L, false, Set.of(2, 9)));

        Optional<LevelProfile> loaded = repository.load(playerId);
        assertTrue(loaded.isPresent());
        assertEquals(777L, loaded.get().points());
        assertEquals(Set.of(2, 9), loaded.get().awardedLevels());
    }

    @Test
    void shouldEnforceProgressionClaimUniquenessOnMysql() {
        StorageSettings.MysqlSettings mysqlSettings = new StorageSettings.MysqlSettings(
                "127.0.0.1",
                mappedPort,
                MYSQL_DB,
                MYSQL_USER,
                MYSQL_PASSWORD,
                false,
                4,
                1,
                3000L,
                60_000L,
                300_000L
        );

        MySqlProfileRepository repository = new MySqlProfileRepository(
                plugin,
                mysqlSettings,
                new RetryExecutor(new StorageSettings.RetrySettings(true, 3, List.of(1L, 1L, 1L))),
                new StorageExceptionTranslator()
        );

        repository.init();

        UUID playerId = UUID.randomUUID();
        assertTrue(repository.tryClaimProgressionKey(playerId, "progress.new_biome", "plains"));
        assertFalse(repository.tryClaimProgressionKey(playerId, "progress.new_biome", "plains"));
        assertTrue(repository.tryClaimProgressionKey(playerId, "progress.new_biome", "savanna"));
    }

    @Test
    void shouldPersistAdvancementSyncMetaOnMysql() {
        StorageSettings.MysqlSettings mysqlSettings = new StorageSettings.MysqlSettings(
                "127.0.0.1",
                mappedPort,
                MYSQL_DB,
                MYSQL_USER,
                MYSQL_PASSWORD,
                false,
                4,
                1,
                3000L,
                60_000L,
                300_000L
        );

        MySqlProfileRepository repository = new MySqlProfileRepository(
                plugin,
                mysqlSettings,
                new RetryExecutor(new StorageSettings.RetrySettings(true, 3, List.of(1L, 1L, 1L))),
                new StorageExceptionTranslator()
        );

        repository.init();
        UUID playerId = UUID.randomUUID();
        repository.saveAdvancementSyncLevel(playerId, 27);
        repository.saveAdvancementSyncLevel(playerId, 19);
        assertEquals(27, repository.loadAdvancementSyncLevel(playerId));
    }

    @Test
    void shouldRepairMissingMetaTableAtRuntimeOnMysql() throws Exception {
        StorageSettings.MysqlSettings mysqlSettings = new StorageSettings.MysqlSettings(
                "127.0.0.1",
                mappedPort,
                MYSQL_DB,
                MYSQL_USER,
                MYSQL_PASSWORD,
                false,
                4,
                1,
                3000L,
                60_000L,
                300_000L
        );

        MySqlProfileRepository repository = new MySqlProfileRepository(
                plugin,
                mysqlSettings,
                new RetryExecutor(new StorageSettings.RetrySettings(true, 3, List.of(1L, 1L, 1L))),
                new StorageExceptionTranslator()
        );

        repository.init();
        UUID playerId = UUID.randomUUID();
        repository.saveAdvancementSyncLevel(playerId, 10);

        try (Connection connection = DriverManager.getConnection(
                "jdbc:mysql://127.0.0.1:" + mappedPort + "/" + MYSQL_DB + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC",
                MYSQL_USER,
                MYSQL_PASSWORD
        ); Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE levelexp_player_meta");
        }

        repository.saveAdvancementSyncLevel(playerId, 14);
        assertEquals(14, repository.loadAdvancementSyncLevel(playerId));
    }

    @Test
    void shouldSerializeConcurrentMutationsWithoutLostUpdates() throws Exception {
        MySqlProfileRepository repository = newRepository();
        repository.init();

        UUID playerId = UUID.randomUUID();
        LevelCurveCalculator curve = new LevelCurveCalculator(100L, 1.2D);
        LevelStateResolver resolver = new LevelStateResolver(curve, 0);
        int operations = 120;
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(12)) {
            java.util.List<Future<?>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < operations; i++) {
                futures.add(executor.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    repository.mutatePlayer(
                            playerId,
                            ProfileMutationRepository.MutationCommand.addPoints(1L, "mysql-concurrent", true),
                            curve,
                            resolver
                    );
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        }

        assertEquals(operations, repository.load(playerId).orElseThrow().points());
    }

    @Test
    void shouldRecordClusterChangesForMutations() {
        MySqlProfileRepository repository = newRepository();
        repository.init();

        UUID playerId = UUID.randomUUID();
        LevelCurveCalculator curve = new LevelCurveCalculator(100L, 1.2D);
        LevelStateResolver resolver = new LevelStateResolver(curve, 0);

        ProfileMutationRepository.MutationResult mutation = repository.mutatePlayer(
                playerId,
                ProfileMutationRepository.MutationCommand.setPoints(250L, "cluster-change", true),
                curve,
                resolver
        );
        assertTrue(mutation.clusterChangeId() > 0L);

        String currentNodeId = "node-" + UUID.randomUUID();
        java.util.List<it.patric.levelexp.core.port.ClusterChangeEntry> entries =
                repository.fetchClusterChangesAfter(Math.max(0L, mutation.clusterChangeId() - 1L), currentNodeId, 50);
        assertFalse(entries.isEmpty());
        assertTrue(entries.stream().anyMatch(entry -> entry.changeId() == mutation.clusterChangeId()));
    }

    private MySqlProfileRepository newRepository() {
        StorageSettings.MysqlSettings mysqlSettings = new StorageSettings.MysqlSettings(
                "127.0.0.1",
                mappedPort,
                MYSQL_DB,
                MYSQL_USER,
                MYSQL_PASSWORD,
                false,
                4,
                1,
                3000L,
                60_000L,
                300_000L
        );
        return new MySqlProfileRepository(
                plugin,
                mysqlSettings,
                new RetryExecutor(new StorageSettings.RetrySettings(true, 3, List.of(1L, 1L, 1L))),
                new StorageExceptionTranslator()
        );
    }

    private static void waitUntilReady() throws Exception {
        long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(90);
        while (System.currentTimeMillis() < deadline) {
            CommandResult ping = exec(List.of(
                    "docker", "exec", containerName,
                    "mysqladmin", "ping",
                    "-h", "127.0.0.1",
                    "-uroot",
                    "-p" + MYSQL_ROOT_PASSWORD,
                    "--silent"
            ));
            if (ping.exitCode == 0) {
                return;
            }
            Thread.sleep(1500L);
        }

        CommandResult logs = exec(List.of("docker", "logs", "--tail", "120", containerName));
        throw new IllegalStateException("MySQL test container not ready in time. Logs:\n" + logs.stdout + "\n" + logs.stderr);
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        }
    }

    private static CommandResult exec(List<String> command) {
        try {
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.environment().put("DOCKER_HOST", "unix:///var/run/docker.sock");
            builder.environment().put("DOCKER_CONTEXT", "default");
            Process process = builder.start();
            boolean completed = process.waitFor(120, TimeUnit.SECONDS);
            if (!completed) {
                process.destroyForcibly();
                return new CommandResult(124, "", "Command timeout: " + String.join(" ", command));
            }
            String stdout = new String(process.getInputStream().readAllBytes());
            String stderr = new String(process.getErrorStream().readAllBytes());
            return new CommandResult(process.exitValue(), stdout, stderr);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new CommandResult(1, "", ex.getMessage());
        } catch (IOException ex) {
            return new CommandResult(1, "", ex.getMessage());
        }
    }

    private record CommandResult(int exitCode, String stdout, String stderr) {
    }
}
