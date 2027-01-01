package com.example.gestionale_auto.config;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

class ApprovedSchemaMigrationTest {
    private JdbcDataSource dataSource;
    private ApprovedSchemaMigration migration;

    @BeforeEach
    void setUp() throws Exception {
        dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:vecto-approved;MODE=MySQL;DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");
        migration = new ApprovedSchemaMigration(dataSource);
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE `iva_registrazioni` (`id` BIGINT PRIMARY KEY, `data_registrazione` DATE)");
            s.execute("CREATE TABLE `iva_regimi_veicoli` (`id` BIGINT PRIMARY KEY, `trattamento` VARCHAR(24))");
            s.execute("INSERT INTO `iva_registrazioni` VALUES (7, DATE '2026-12-01')");
        }
    }

    @Test
    void createsOnlyApprovedObjectsAndPreservesExistingRows() throws Exception {
        try (Connection c = dataSource.getConnection()) {
            migration.apply(c, "db/migration/h2/V20270101_01__approved_schema_tranche_a.sql", c.getCatalog());
            assertEquals(1, count(c, "SELECT COUNT(*) FROM `iva_registrazioni` WHERE id=7 AND data_registrazione=DATE '2026-12-01'"));
            assertTrue(columnExists(c, "iva_registrazioni", "data_ricezione"));
            assertTrue(columnExists(c, "iva_registrazioni", "data_competenza_detrazione"));
            assertTrue(columnExists(c, "iva_regimi_veicoli", "attestazione"));
            assertTrue(tableExists(c, "iva_operazioni_idempotenti"));
            assertTrue(tableExists(c, "iva_prove_pagamento_documento"));
            assertTrue(tableExists(c, "importazioni_zip_orphan_scan"));
            assertTrue(indexExists(c, "iva_operazioni_idempotenti", "idx_iva_idempotenza_creata"));
            assertTrue(indexExists(c, "iva_prove_pagamento_documento", "idx_iva_prova_pagamento_doc"));
            assertFalse(tableExists(c, "iva_riconciliazioni_acconti"));
            assertFalse(tableExists(c, "gestionale_auto"));
        }
    }

    @Test
    void secondRunIsNoOp() throws Exception {
        try (Connection c = dataSource.getConnection()) {
            migration.apply(c, "db/migration/h2/V20270101_01__approved_schema_tranche_a.sql", c.getCatalog());
            migration.apply(c, "db/migration/h2/V20270101_01__approved_schema_tranche_a.sql", c.getCatalog());
            assertEquals(1, count(c, "SELECT COUNT(*) FROM `iva_registrazioni`"));
            assertEquals(3, count(c, "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME IN ('IVA_OPERAZIONI_IDEMPOTENTI','IVA_PROVE_PAGAMENTO_DOCUMENTO','IMPORTAZIONI_ZIP_ORPHAN_SCAN')"));
        }
    }

    @Test
    void usesCurrentJdbcCatalogForMetadata() throws Exception {
        try (Connection c = dataSource.getConnection()) {
            String catalog = c.getCatalog();
            assertNotNull(catalog);
            assertFalse(catalog.isBlank());
            migration.apply(c, "db/migration/h2/V20270101_01__approved_schema_tranche_a.sql", catalog);
            try (ResultSet rs = c.getMetaData().getColumns(catalog, null, "iva_registrazioni", "data_ricezione")) {
                assertTrue(rs.next());
            }
        }
    }


    @Test
    void emptySchemaCreatesIndependentApprovedTablesAndDefersLegacyColumns() throws Exception {
        JdbcDataSource empty = new JdbcDataSource();
        empty.setURL("jdbc:h2:mem:vecto-empty-" + java.util.UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        empty.setUser("sa");
        ApprovedSchemaMigration runner = new ApprovedSchemaMigration(empty);
        try (Connection c = empty.getConnection()) {
            runner.apply(c, "db/migration/h2/V20270101_01__approved_schema_tranche_a.sql", c.getCatalog());
            assertTrue(tableExists(c, "iva_operazioni_idempotenti"));
            assertTrue(tableExists(c, "iva_prove_pagamento_documento"));
            assertTrue(tableExists(c, "importazioni_zip_orphan_scan"));
            assertFalse(tableExists(c, "iva_registrazioni"));
            try (Statement s = c.createStatement()) {
                s.execute("CREATE TABLE `iva_registrazioni` (`id` BIGINT PRIMARY KEY)");
                s.execute("CREATE TABLE `iva_regimi_veicoli` (`id` BIGINT PRIMARY KEY)");
            }
            runner.apply(c, "db/migration/h2/V20270101_01__approved_schema_tranche_a.sql", c.getCatalog());
            assertTrue(columnExists(c, "iva_registrazioni", "data_ricezione"));
            assertTrue(columnExists(c, "iva_regimi_veicoli", "attestazione"));
        }
    }

    private boolean columnExists(Connection c, String table, String column) throws Exception {
        try (ResultSet rs = c.getMetaData().getColumns(c.getCatalog(), null, table, column)) { return rs.next(); }
    }
    private boolean tableExists(Connection c, String table) throws Exception {
        try (ResultSet rs = c.getMetaData().getTables(c.getCatalog(), null, table, new String[]{"TABLE"})) { return rs.next(); }
    }
    private boolean indexExists(Connection c, String table, String index) throws Exception {
        try (ResultSet rs = c.getMetaData().getIndexInfo(c.getCatalog(), null, table, false, false)) {
            while (rs.next()) if (index.equalsIgnoreCase(rs.getString("INDEX_NAME"))) return true;
            return false;
        }
    }
    private int count(Connection c, String sql) throws Exception {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) { rs.next(); return rs.getInt(1); }
    }
}
