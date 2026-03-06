package it.patric.levelexp.infrastructure.storage.jdbc;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;

public class SchemaVersionDao {

    public void ensureTable(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS levelexp_schema_version (
                        version INT PRIMARY KEY,
                        description VARCHAR(255) NOT NULL,
                        applied_at_epoch_ms BIGINT NOT NULL
                    )
                    """);
        }
    }

    public Set<Integer> loadedVersions(Connection connection) throws SQLException {
        Set<Integer> out = new HashSet<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT version FROM levelexp_schema_version"
        )) {
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    out.add(resultSet.getInt("version"));
                }
            }
        }
        return out;
    }

    public void markApplied(Connection connection, int version, String description) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO levelexp_schema_version (version, description, applied_at_epoch_ms) VALUES (?, ?, ?)"
        )) {
            statement.setInt(1, version);
            statement.setString(2, description);
            statement.setLong(3, System.currentTimeMillis());
            statement.executeUpdate();
        }
    }
}
