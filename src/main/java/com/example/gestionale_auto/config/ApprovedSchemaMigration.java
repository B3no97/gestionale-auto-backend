package com.example.gestionale_auto.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Applies only reviewed additive DDL before Hibernate starts. No schema-history table is created. */
@Component
public class ApprovedSchemaMigration implements InitializingBean {
    private static final Pattern DIRECTIVE = Pattern.compile("-- @(column|index) ([a-zA-Z0-9_]+) ([a-zA-Z0-9_]+)");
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
            String product = connection.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT);
            String resource = product.contains("h2")
                    ? "db/migration/h2/V20270101_01__approved_schema_tranche_a.sql"
                    : "db/migration/tidb/V20270101_01__approved_schema_tranche_a.sql";
            apply(connection, resource, catalog);
        }
    }

    void apply(Connection connection, String resource, String catalog) throws Exception {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new ClassPathResource(resource).getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            StringBuilder sql = new StringBuilder();
            String kind = null, table = null, object = null;
            while ((line = reader.readLine()) != null) {
                Matcher matcher = DIRECTIVE.matcher(line.trim());
                if (matcher.matches()) {
                    kind = matcher.group(1);
                    table = matcher.group(2);
                    object = matcher.group(3);
                    continue;
                }
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("--")) continue;
                sql.append(line).append('\n');
                if (trimmed.endsWith(";")) {
                    String statement = sql.toString().trim();
                    statement = statement.substring(0, statement.length() - 1).trim();
                    if (kind == null) {
                        execute(connection, statement);
                    } else if (tableExists(connection, catalog, table)
                            && !objectExists(connection, catalog, kind, table, object)) {
                        execute(connection, statement);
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

    private boolean tableExists(Connection connection, String catalog, String table) throws SQLException {
        if (isH2(connection)) {
            try (ResultSet rs = connection.getMetaData().getTables(catalog, "PUBLIC", table, new String[]{"TABLE"})) {
                return rs.next();
            }
        }
        String sql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?";
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, catalog);
            statement.setString(2, table);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    private boolean objectExists(Connection connection, String catalog, String kind, String table, String object)
            throws SQLException {
        if (isH2(connection)) {
            if ("column".equals(kind)) {
                try (ResultSet rs = connection.getMetaData().getColumns(catalog, "PUBLIC", table, object)) {
                    return rs.next();
                }
            }
            try (ResultSet rs = connection.getMetaData().getIndexInfo(catalog, "PUBLIC", table, false, false)) {
                while (rs.next()) if (object.equalsIgnoreCase(rs.getString("INDEX_NAME"))) return true;
                return false;
            }
        }
        String sql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA."
                + ("column".equals(kind) ? "COLUMNS" : "STATISTICS")
                + " WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? AND "
                + ("column".equals(kind) ? "COLUMN_NAME" : "INDEX_NAME") + " = ?";
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, catalog);
            statement.setString(2, table);
            statement.setString(3, object);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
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
