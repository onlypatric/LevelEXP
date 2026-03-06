package it.patric.levelexp.infrastructure.storage.jdbc;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.JarURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import javax.sql.DataSource;
import org.bukkit.plugin.java.JavaPlugin;

public class MigrationRunner {

    private static final Pattern MIGRATION_PATTERN = Pattern.compile("^V(\\d+)__([a-zA-Z0-9_\\-]+)\\.sql$");

    private final JavaPlugin plugin;
    private final String backendId;
    private final DataSource dataSource;
    private final SchemaVersionDao schemaVersionDao;

    public MigrationRunner(JavaPlugin plugin, String backendId, DataSource dataSource, SchemaVersionDao schemaVersionDao) {
        this.plugin = plugin;
        this.backendId = backendId;
        this.dataSource = dataSource;
        this.schemaVersionDao = schemaVersionDao;
    }

    public void migrate() throws SQLException {
        List<MigrationFile> migrations = loadMigrationFiles();
        if (migrations.isEmpty()) {
            return;
        }

        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                schemaVersionDao.ensureTable(connection);
                Set<Integer> applied = schemaVersionDao.loadedVersions(connection);

                for (MigrationFile migration : migrations) {
                    if (applied.contains(migration.version())) {
                        continue;
                    }
                    executeSql(connection, migration.content());
                    schemaVersionDao.markApplied(connection, migration.version(), migration.description());
                    plugin.getLogger().info("Applied DB migration backend=" + backendId + " version=" + migration.version());
                }
                connection.commit();
            } catch (SQLException ex) {
                connection.rollback();
                throw ex;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    private List<MigrationFile> loadMigrationFiles() {
        List<MigrationFile> migrations = new ArrayList<>();
        for (String resourceName : discoverMigrationResources()) {
            InputStream inputStream = plugin.getResource(resourceName);
            if (inputStream == null) {
                inputStream = plugin.getClass().getClassLoader().getResourceAsStream(resourceName);
            }
            if (inputStream == null) {
                continue;
            }
            String filename = resourceName.substring(resourceName.lastIndexOf('/') + 1);
            Matcher matcher = MIGRATION_PATTERN.matcher(filename);
            if (!matcher.matches()) {
                continue;
            }
            int version = Integer.parseInt(matcher.group(1));
            String description = matcher.group(2);
            String content = readAll(inputStream);
            migrations.add(new MigrationFile(version, description, content));
        }

        migrations.sort(Comparator.comparingInt(MigrationFile::version));
        return migrations;
    }

    private List<String> discoverMigrationResources() {
        String base = "db/migration/" + backendId + "/";
        Set<String> resources = new LinkedHashSet<>();
        discoverFromClassLoader(base, resources);
        discoverFromCodeSource(base, resources);
        if (resources.isEmpty()) {
            for (int version = 1; version <= 50; version++) {
                String[] suffixes = {"init", "migration", "progression_claims", "player_meta_adv_sync", "cluster_changes"};
                for (String suffix : suffixes) {
                    String fallback = base + "V" + version + "__" + suffix + ".sql";
                    if (plugin.getResource(fallback) != null) {
                        resources.add(fallback);
                    }
                }
            }
        }
        return resources.stream()
                .filter(name -> MIGRATION_PATTERN.matcher(name.substring(name.lastIndexOf('/') + 1)).matches())
                .sorted(Comparator.comparingInt(this::extractVersion).thenComparing(name -> name))
                .toList();
    }

    private void discoverFromClassLoader(String base, Set<String> resources) {
        try {
            Enumeration<URL> roots = plugin.getClass().getClassLoader().getResources(base);
            while (roots.hasMoreElements()) {
                URL root = roots.nextElement();
                if ("file".equalsIgnoreCase(root.getProtocol())) {
                    Path rootPath = Paths.get(root.toURI());
                    collectFromDirectory(base, rootPath, resources);
                } else if ("jar".equalsIgnoreCase(root.getProtocol())) {
                    JarURLConnection connection = (JarURLConnection) root.openConnection();
                    try (JarFile jar = connection.getJarFile()) {
                        collectFromJar(base, jar, resources);
                    }
                }
            }
        } catch (Exception ignored) {
            // Fallback discovery below handles failures.
        }
    }

    private void discoverFromCodeSource(String base, Set<String> resources) {
        try {
            URL location = plugin.getClass().getProtectionDomain().getCodeSource().getLocation();
            URI uri = location.toURI();
            Path path = Paths.get(uri);
            if (Files.isDirectory(path)) {
                collectFromDirectory(base, path.resolve(base), resources);
                collectFromDirectory(base, path.resolveSibling("resources").resolve("main").resolve(base), resources);
            } else if (Files.isRegularFile(path)) {
                try (JarFile jarFile = new JarFile(path.toFile())) {
                    collectFromJar(base, jarFile, resources);
                }
            }
        } catch (Exception ignored) {
            // Best-effort discovery only.
        }
    }

    private void collectFromDirectory(String base, Path basePath, Set<String> resources) {
        if (basePath == null || !Files.exists(basePath)) {
            return;
        }
        try (Stream<Path> stream = Files.walk(basePath)) {
            stream.filter(path -> Files.isRegularFile(path) && path.getFileName().toString().endsWith(".sql"))
                    .forEach(path -> {
                        Path relative = basePath.relativize(path);
                        String resourceName = base + relative.toString().replace('\\', '/');
                        resources.add(resourceName);
                    });
        } catch (IOException ignored) {
            // Best-effort discovery only.
        }
    }

    private void collectFromJar(String base, JarFile jarFile, Set<String> resources) {
        Enumeration<JarEntry> entries = jarFile.entries();
        while (entries.hasMoreElements()) {
            JarEntry entry = entries.nextElement();
            String name = entry.getName();
            if (!entry.isDirectory() && name.startsWith(base) && name.endsWith(".sql")) {
                resources.add(name);
            }
        }
    }

    private int extractVersion(String resourceName) {
        String filename = resourceName.substring(resourceName.lastIndexOf('/') + 1);
        Matcher matcher = MIGRATION_PATTERN.matcher(filename);
        if (!matcher.matches()) {
            return Integer.MAX_VALUE;
        }
        return Integer.parseInt(matcher.group(1));
    }

    private void executeSql(Connection connection, String script) throws SQLException {
        for (String statementSql : splitStatements(script)) {
            try (Statement statement = connection.createStatement()) {
                statement.execute(statementSql);
            }
        }
    }

    private List<String> splitStatements(String script) {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inString = false;

        for (int i = 0; i < script.length(); i++) {
            char c = script.charAt(i);
            if (c == '\'') {
                inString = !inString;
            }
            if (!inString && c == ';') {
                String candidate = current.toString().trim();
                if (!candidate.isEmpty()) {
                    statements.add(candidate);
                }
                current.setLength(0);
                continue;
            }
            current.append(c);
        }

        String tail = current.toString().trim();
        if (!tail.isEmpty()) {
            statements.add(tail);
        }
        return statements;
    }

    private String readAll(InputStream inputStream) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            StringBuilder builder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.startsWith("--")) {
                    continue;
                }
                builder.append(line).append('\n');
            }
            return builder.toString();
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to read migration file for backend " + backendId, ex);
        }
    }

    private record MigrationFile(int version, String description, String content) {
    }
}
