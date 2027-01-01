package com.example.gestionale_auto.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.ResultSet;

import static org.junit.jupiter.api.Assertions.*;

class StagingH2PersistenceTest {
    @TempDir Path tempDir;

    @Test
    void fileDatabaseSurvivesConnectionCloseAndReopen() throws Exception {
        Path database = tempDir.resolve("gestionale_auto");
        String url = "jdbc:h2:file:" + database.toAbsolutePath()
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_ON_EXIT=FALSE;AUTO_SERVER=FALSE";

        try (var connection = DriverManager.getConnection(url, "vecto_stage_test", "test-only-password");
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE persistence_probe (id BIGINT PRIMARY KEY, probe_value VARCHAR(80))");
            statement.executeUpdate("INSERT INTO persistence_probe (id, probe_value) VALUES (1, 'persisted')");
        }

        try (var reopened = DriverManager.getConnection(url, "vecto_stage_test", "test-only-password");
             var statement = reopened.createStatement();
             ResultSet result = statement.executeQuery("SELECT probe_value FROM persistence_probe WHERE id = 1")) {
            assertTrue(result.next());
            assertEquals("persisted", result.getString(1));
            assertFalse(result.next());
        }
    }
}
