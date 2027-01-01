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
        dataSource.setURL("jdbc:h2:mem:vecto-approved-" + java.util.UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");
        migration = new ApprovedSchemaMigration(dataSource);
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE SCHEMA IF NOT EXISTS gestionale_auto");
            c.setSchema("GESTIONALE_AUTO");
            s.execute("CREATE TABLE `iva_registrazioni` (`id` BIGINT PRIMARY KEY, `data_registrazione` DATE)");
            s.execute("CREATE TABLE `iva_regimi_veicoli` (`id` BIGINT PRIMARY KEY, `trattamento` VARCHAR(24))");
            s.execute("CREATE TABLE `iva_registrazioni_righe` (`id` BIGINT PRIMARY KEY)");
            s.execute("CREATE TABLE `iva_liquidazioni_periodiche` (`id` BIGINT PRIMARY KEY)");
            s.execute("CREATE TABLE `importazioni_documentali` (`id` BIGINT PRIMARY KEY)");
            s.execute("INSERT INTO `iva_registrazioni` VALUES (7, DATE '2026-12-01')");
        }
    }

    private Connection connection() throws Exception {
        Connection c = dataSource.getConnection();
        c.setSchema("GESTIONALE_AUTO");
        return c;
    }

    @Test
    void createsOnlyApprovedObjectsAndPreservesExistingRows() throws Exception {
        try (Connection c = connection()) {
            migration.apply(c, "db/migration/h2/V20270101_01__approved_schema_tranche_a.sql", c.getCatalog());
            assertEquals(1, count(c, "SELECT COUNT(*) FROM `iva_registrazioni` WHERE id=7 AND data_registrazione=DATE '2026-12-01'"));
            assertTrue(columnExists(c, "iva_registrazioni", "data_ricezione"));
            assertTrue(columnExists(c, "iva_registrazioni", "data_competenza_detrazione"));
            assertTrue(columnExists(c, "iva_regimi_veicoli", "identita_veicolo_verificata"));
            assertTrue(columnExists(c, "iva_regimi_veicoli", "provenienza_verificata"));
            assertTrue(columnExists(c, "iva_regimi_veicoli", "mancata_detraibilita_documentata"));
            assertTrue(columnExists(c, "iva_regimi_veicoli", "tipologia_cedente"));
            assertTrue(columnExists(c, "iva_regimi_veicoli", "riferimento_prova"));
            assertTrue(columnExists(c, "iva_regimi_veicoli", "attestazione"));
            assertTrue(tableExists(c, "iva_operazioni_idempotenti"));
            assertTrue(tableExists(c, "iva_prove_pagamento_documento"));
            assertTrue(tableExists(c, "importazioni_zip_orphan_scan"));
            for (String table : new String[]{"iva_riconciliazioni_acconti", "iva_liquidazioni_rettifiche",
                    "iva_differimenti_trimestrali", "iva_riconciliazioni_annuali", "iva_proposte_f24",
                    "iva_proposte_f24_annuali", "importazioni_zip_batch", "importazioni_zip_batch_voci"}) {
                assertTrue(tableExists(c, table), "Tabella non creata: " + table);
            }
            assertTrue(columnExists(c, "iva_riconciliazioni_annuali", "interessi_dichiarazione"));
            assertTrue(columnExists(c, "iva_proposte_f24", "scadenza"));
            assertTrue(columnExists(c, "iva_proposte_f24", "acconto_6035_applicato"));
            assertTrue(indexExists(c, "iva_riconciliazioni_acconti", "idx_iva_acconto_veicolo"));
            assertTrue(indexExists(c, "iva_liquidazioni_rettifiche", "idx_iva_liq_rettifica_periodo"));
            assertTrue(indexExists(c, "iva_differimenti_trimestrali", "idx_iva_differimento_stato_scadenza"));
            assertTrue(indexExists(c, "iva_riconciliazioni_annuali", "idx_iva_riconciliazione_annuale_stato"));
            assertTrue(indexExists(c, "iva_proposte_f24", "idx_iva_proposta_f24_liquidazione"));
            assertTrue(indexExists(c, "iva_proposte_f24_annuali", "idx_iva_proposta_f24_annuale_anno"));
            assertTrue(indexExists(c, "importazioni_zip_batch", "idx_importazioni_zip_stato"));
            assertTrue(indexExists(c, "importazioni_zip_batch_voci", "idx_importazioni_zip_voci_stato"));
            assertTrue(indexExists(c, "iva_operazioni_idempotenti", "idx_iva_idempotenza_creata"));
            assertTrue(indexExists(c, "iva_prove_pagamento_documento", "idx_iva_prova_pagamento_doc"));
            assertTrue(foreignKeyExists(c, "iva_riconciliazioni_acconti", "riga_acconto_id", "iva_registrazioni_righe"));
            assertTrue(foreignKeyExists(c, "iva_riconciliazioni_acconti", "riga_finale_id", "iva_registrazioni_righe"));
            assertTrue(foreignKeyExists(c, "iva_liquidazioni_rettifiche", "liquidazione_id", "iva_liquidazioni_periodiche"));
            assertTrue(foreignKeyExists(c, "iva_differimenti_trimestrali", "liquidazione_id", "iva_liquidazioni_periodiche"));
            assertTrue(foreignKeyExists(c, "iva_differimenti_trimestrali", "liquidazione_riscossione_id", "iva_liquidazioni_periodiche"));
            assertTrue(foreignKeyExists(c, "iva_proposte_f24", "liquidazione_id", "iva_liquidazioni_periodiche"));
            assertTrue(foreignKeyExists(c, "iva_proposte_f24_annuali", "riconciliazione_annuale_id", "iva_riconciliazioni_annuali"));
            assertTrue(foreignKeyExists(c, "importazioni_zip_batch_voci", "batch_id", "importazioni_zip_batch"));
            assertTrue(foreignKeyExists(c, "importazioni_zip_batch_voci", "importazione_id", "importazioni_documentali"));
            assertFalse(tableExists(c, "gestionale_auto"));
        }
    }

    @Test
    void secondRunIsNoOp() throws Exception {
        try (Connection c = connection()) {
            migration.apply(c, "db/migration/h2/V20270101_01__approved_schema_tranche_a.sql", c.getCatalog());
            migration.apply(c, "db/migration/h2/V20270101_01__approved_schema_tranche_a.sql", c.getCatalog());
            assertEquals(1, count(c, "SELECT COUNT(*) FROM `iva_registrazioni`"));
            assertEquals(11, count(c, "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='GESTIONALE_AUTO' AND LOWER(TABLE_NAME) IN ('iva_operazioni_idempotenti','iva_prove_pagamento_documento','importazioni_zip_orphan_scan','iva_riconciliazioni_acconti','iva_liquidazioni_rettifiche','iva_differimenti_trimestrali','iva_riconciliazioni_annuali','iva_proposte_f24','iva_proposte_f24_annuali','importazioni_zip_batch','importazioni_zip_batch_voci')"));
        }
    }

    @Test
    void emptyExtensionSchemaCreatesAllApprovedTablesWhenCoreParentsExist() throws Exception {
        JdbcDataSource empty = new JdbcDataSource();
        empty.setURL("jdbc:h2:mem:vecto-empty-" + java.util.UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        empty.setUser("sa");
        ApprovedSchemaMigration runner = new ApprovedSchemaMigration(empty);
        try (Connection c = empty.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE SCHEMA IF NOT EXISTS gestionale_auto");
            c.setSchema("GESTIONALE_AUTO");
            s.execute("CREATE TABLE `iva_registrazioni_righe` (`id` BIGINT PRIMARY KEY)");
            s.execute("CREATE TABLE `iva_liquidazioni_periodiche` (`id` BIGINT PRIMARY KEY)");
            s.execute("CREATE TABLE `importazioni_documentali` (`id` BIGINT PRIMARY KEY)");
            runner.apply(c, "db/migration/h2/V20270101_01__approved_schema_tranche_a.sql", c.getCatalog());
            for (String table : new String[]{"iva_operazioni_idempotenti", "iva_prove_pagamento_documento",
                    "importazioni_zip_orphan_scan", "iva_riconciliazioni_acconti", "iva_liquidazioni_rettifiche",
                    "iva_differimenti_trimestrali", "iva_riconciliazioni_annuali", "iva_proposte_f24",
                    "iva_proposte_f24_annuali", "importazioni_zip_batch", "importazioni_zip_batch_voci"}) {
                assertTrue(tableExists(c, table), "Tabella non creata nello schema vuoto: " + table);
            }
        }
    }

    @Test
    void runnerSelectsH2ApplicationSchemaAndIsIdempotent() throws Exception {
        migration.afterPropertiesSet();
        migration.afterPropertiesSet();
        try (Connection c = connection()) {
            assertTrue(tableExists(c, "iva_operazioni_idempotenti"));
            assertEquals(11, count(c, "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='GESTIONALE_AUTO' AND LOWER(TABLE_NAME) IN ('iva_operazioni_idempotenti','iva_prove_pagamento_documento','importazioni_zip_orphan_scan','iva_riconciliazioni_acconti','iva_liquidazioni_rettifiche','iva_differimenti_trimestrali','iva_riconciliazioni_annuali','iva_proposte_f24','iva_proposte_f24_annuali','importazioni_zip_batch','importazioni_zip_batch_voci')"));
            assertEquals(0, count(c, "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='PUBLIC' AND LOWER(TABLE_NAME)='iva_operazioni_idempotenti'"));
        }
    }

    @Test
    void usesCurrentJdbcCatalogForMetadata() throws Exception {
        try (Connection c = connection()) {
            String catalog = c.getCatalog();
            assertNotNull(catalog);
            assertFalse(catalog.isBlank());
            assertTrue(catalog.contains("-"), "Il catalogo H2 di test deve contenere trattini: " + catalog);
            migration.apply(c, "db/migration/h2/V20270101_01__approved_schema_tranche_a.sql", catalog);
            assertTrue(columnExists(c, "iva_registrazioni", "data_ricezione"));
        }
    }

    private boolean columnExists(Connection c, String table, String column) throws Exception {
        String sql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA='GESTIONALE_AUTO' AND LOWER(TABLE_NAME) = LOWER(?) AND LOWER(COLUMN_NAME) = LOWER(?)";
        try (var s = c.prepareStatement(sql)) {
            s.setString(1, table); s.setString(2, column);
            try (ResultSet rs = s.executeQuery()) { return rs.next() && rs.getInt(1) > 0; }
        }
    }
    private boolean tableExists(Connection c, String table) throws Exception {
        String sql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='GESTIONALE_AUTO' AND LOWER(TABLE_NAME) = LOWER(?)";
        try (var s = c.prepareStatement(sql)) {
            s.setString(1, table);
            try (ResultSet rs = s.executeQuery()) { return rs.next() && rs.getInt(1) > 0; }
        }
    }
    private boolean indexExists(Connection c, String table, String index) throws Exception {
        String sql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA.INDEXES WHERE TABLE_SCHEMA='GESTIONALE_AUTO' AND LOWER(TABLE_NAME) = LOWER(?) AND LOWER(INDEX_NAME) = LOWER(?)";
        try (var s = c.prepareStatement(sql)) {
            s.setString(1, table); s.setString(2, index);
            try (ResultSet rs = s.executeQuery()) { return rs.next() && rs.getInt(1) > 0; }
        }
    }
    private boolean foreignKeyExists(Connection c, String table, String column, String referencedTable) throws Exception {
        try (ResultSet rs = c.getMetaData().getImportedKeys(c.getCatalog(), c.getSchema(), table.toUpperCase(java.util.Locale.ROOT))) {
            while (rs.next()) {
                if (column.equalsIgnoreCase(rs.getString("FKCOLUMN_NAME"))
                        && referencedTable.equalsIgnoreCase(rs.getString("PKTABLE_NAME"))) return true;
            }
        }
        return false;
    }
    private int count(Connection c, String sql) throws Exception {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) { rs.next(); return rs.getInt(1); }
    }
}
