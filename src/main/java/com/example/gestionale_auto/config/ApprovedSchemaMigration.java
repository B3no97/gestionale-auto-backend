package com.example.gestionale_auto.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Applies reviewed additive DDL before Hibernate starts. No migration-history table is created. */
@Component
public class ApprovedSchemaMigration implements InitializingBean, HibernatePropertiesCustomizer {
    private static final Pattern DIRECTIVE = Pattern.compile("-- @(column|index) ([a-zA-Z0-9_]+) ([a-zA-Z0-9_]+)");
    private static final Pattern CREATE_TABLE = Pattern.compile("(?is)^CREATE\\s+TABLE\\s+IF\\s+NOT\\s+EXISTS\\s+`?([a-zA-Z0-9_]+)`?.*");
    private static final Map<String, Set<String>> PREREQUISITES = Map.of(
            "iva_riconciliazioni_acconti", Set.of("iva_registrazioni_righe"),
            "iva_liquidazioni_rettifiche", Set.of("iva_liquidazioni_periodiche"),
            "iva_differimenti_trimestrali", Set.of("iva_liquidazioni_periodiche"),
            "iva_proposte_f24", Set.of("iva_liquidazioni_periodiche"),
            "iva_proposte_f24_annuali", Set.of("iva_riconciliazioni_annuali"),
            "importazioni_zip_batch_voci", Set.of("importazioni_zip_batch", "importazioni_documentali")
    );

    private final DataSource dataSource;

    public ApprovedSchemaMigration(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            String catalog = connection.getCatalog();
            if (catalog == null || catalog.isBlank()) {
                throw new IllegalStateException("Il datasource non espone un catalogo JDBC corrente.");
            }
            boolean h2 = isH2(connection);
            if (h2) selectExistingApplicationSchema(connection, catalog);
            String resource = h2
                    ? "db/migration/h2/V20270101_01__approved_schema_tranche_a.sql"
                    : "db/migration/tidb/V20270101_01__approved_schema_tranche_a.sql";
            apply(connection, resource, catalog);
        }
    }

    /**
     * Hibernate discovers this customizer while constructing entityManagerFactory. Because this
     * bean also implements InitializingBean, the approved DDL is completed before Hibernate
     * builds its metadata and opens the persistence unit.
     */
    @Override
    public void customize(Map<String, Object> hibernateProperties) {
        // Ordering hook only; migration settings are intentionally not mutable here.
    }

    void apply(Connection connection, String resource, String catalog) throws Exception {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new ClassPathResource(resource).getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            StringBuilder sql = new StringBuilder();
            String kind = null, table = null, object = null;
            while ((line = reader.readLine()) != null) {
                Matcher directive = DIRECTIVE.matcher(line.trim());
                if (directive.matches()) {
                    kind = directive.group(1);
                    table = directive.group(2);
                    object = directive.group(3);
                    continue;
                }
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("--")) continue;
                sql.append(line).append('\n');
                if (trimmed.endsWith(";")) {
                    String statement = sql.toString().trim();
                    statement = statement.substring(0, statement.length() - 1).trim();
                    if (kind != null) {
                        if (tableExists(connection, catalog, table) &&
                                !objectExists(connection, catalog, kind, table, object)) {
                            execute(connection, statement);
                        }
                    } else {
                        Matcher create = CREATE_TABLE.matcher(statement);
                        if (!create.matches() || prerequisitesExist(connection, catalog, create.group(1))) {
                            execute(connection, statement);
                        }
                    }
                    sql.setLength(0);
                    kind = table = object = null;
                }
            }
            if (!sql.toString().isBlank()) {
                throw new IllegalStateException("Statement SQL senza terminatore ';' in " + resource);
            }
        }
    }

    private boolean prerequisitesExist(Connection connection, String catalog, String table) throws SQLException {
        for (String prerequisite : PREREQUISITES.getOrDefault(table, Set.of())) {
            if (!tableExists(connection, catalog, prerequisite)) return false;
        }
        return true;
    }

    private void selectExistingApplicationSchema(Connection connection, String catalog) throws SQLException {
        try (ResultSet schemas = connection.getMetaData().getSchemas(catalog, null)) {
            while (schemas.next()) {
                String schema = schemas.getString("TABLE_SCHEM");
                if ("gestionale_auto".equalsIgnoreCase(schema)) {
                    connection.setSchema(schema);
                    return;
                }
            }
        }
        throw new IllegalStateException(
                "Schema H2 'gestionale_auto' assente: configurare lo schema di test prima del bootstrap.");
    }

    private boolean tableExists(Connection connection, String catalog, String table) throws SQLException {
        if (isH2(connection)) {
            String schema = connection.getSchema();
            String sql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES "
                    + "WHERE LOWER(TABLE_SCHEMA) = LOWER(?) AND LOWER(TABLE_NAME) = LOWER(?)";
            try (var statement = connection.prepareStatement(sql)) {
                statement.setString(1, schema);
                statement.setString(2, table);
                try (ResultSet rs = statement.executeQuery()) { return rs.next() && rs.getInt(1) > 0; }
            }
        }
        String sql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?";
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, catalog);
            statement.setString(2, table);
            try (ResultSet rs = statement.executeQuery()) { return rs.next() && rs.getInt(1) > 0; }
        }
    }

    private boolean objectExists(Connection connection, String catalog, String kind, String table, String object)
            throws SQLException {
        String sql;
        if (isH2(connection)) {
            sql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA."
                    + ("column".equals(kind) ? "COLUMNS" : "INDEXES")
                    + " WHERE LOWER(TABLE_SCHEMA) = LOWER(?) AND LOWER(TABLE_NAME) = LOWER(?) AND LOWER("
                    + ("column".equals(kind) ? "COLUMN_NAME" : "INDEX_NAME") + ") = LOWER(?)";
            try (var statement = connection.prepareStatement(sql)) {
                statement.setString(1, connection.getSchema());
                statement.setString(2, table);
                statement.setString(3, object);
                try (ResultSet rs = statement.executeQuery()) { return rs.next() && rs.getInt(1) > 0; }
            }
        }
        sql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA."
                + ("column".equals(kind) ? "COLUMNS" : "STATISTICS")
                + " WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? AND "
                + ("column".equals(kind) ? "COLUMN_NAME" : "INDEX_NAME") + " = ?";
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, catalog);
            statement.setString(2, table);
            statement.setString(3, object);
            try (ResultSet rs = statement.executeQuery()) { return rs.next() && rs.getInt(1) > 0; }
        }
    }

    private boolean isH2(Connection connection) throws SQLException {
        return connection.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT).contains("h2");
    }

    private void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
