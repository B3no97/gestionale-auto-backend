package com.example.gestionale_auto.amministrazione.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
import java.util.HexFormat;
import java.util.Map;
import java.util.zip.ZipInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ResetFisicoDocumentiServiceTest {
    private static final String SECRET = "test-secret-with-at-least-thirty-two-characters";
    private DataSource dataSource;
    private JdbcTemplate jdbc;
    private StorageDocumentiService storage;
    private ResetFisicoDocumentiService service;

    @BeforeEach
    void setUp() throws Exception {
        var ds = new DriverManagerDataSource("jdbc:h2:mem:reset_" + System.nanoTime() + ";DB_CLOSE_DELAY=-1", "sa", "");
        ds.setDriverClassName("org.h2.Driver");
        dataSource = ds;
        jdbc = new JdbcTemplate(dataSource);
        storage = mock(StorageDocumentiService.class);
        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement()) {
            st.execute("CREATE SCHEMA gestionale_auto");
            st.execute("CREATE TABLE gestionale_auto.admin_documenti (id BIGINT PRIMARY KEY, anagrafica_id BIGINT, stato VARCHAR(20), data_scadenza DATE, dati_estratti CLOB)");
            st.execute("CREATE TABLE gestionale_auto.admin_documenti_allegati (id BIGINT PRIMARY KEY, documento_id BIGINT, nome_originale VARCHAR(255), percorso_storage VARCHAR(500), sha256 VARCHAR(64), CONSTRAINT fk_reset_attachment_doc FOREIGN KEY (documento_id) REFERENCES gestionale_auto.admin_documenti(id))");
            st.execute("CREATE TABLE gestionale_auto.importazioni_documentali (id BIGINT PRIMARY KEY, documento_id BIGINT, stato VARCHAR(24), nome_originale VARCHAR(255), percorso_storage VARCHAR(500), sha256 VARCHAR(64), anteprima_json CLOB, CONSTRAINT fk_reset_queue_doc FOREIGN KEY (documento_id) REFERENCES gestionale_auto.admin_documenti(id))");
            st.execute("CREATE TABLE gestionale_auto.iva_registrazioni (id BIGINT PRIMARY KEY, documento_id BIGINT, CONSTRAINT fk_reset_iva_doc FOREIGN KEY (documento_id) REFERENCES gestionale_auto.admin_documenti(id))");
            st.execute("CREATE TABLE gestionale_auto.iva_registrazioni_righe (id BIGINT PRIMARY KEY, registrazione_id BIGINT, CONSTRAINT fk_reset_iva_righe FOREIGN KEY (registrazione_id) REFERENCES gestionale_auto.iva_registrazioni(id))");
            st.execute("CREATE TABLE gestionale_auto.iva_registrazioni_eventi (id BIGINT PRIMARY KEY, registrazione_id BIGINT, CONSTRAINT fk_reset_iva_eventi FOREIGN KEY (registrazione_id) REFERENCES gestionale_auto.iva_registrazioni(id))");
            st.execute("CREATE TABLE gestionale_auto.iva_operazioni_margine (id BIGINT PRIMARY KEY)");
            st.execute("CREATE TABLE gestionale_auto.iva_liquidazioni_periodiche (id BIGINT PRIMARY KEY)");
            st.execute("CREATE TABLE gestionale_auto.iva_liquidazioni_margine_globale (id BIGINT PRIMARY KEY)");
            st.execute("CREATE TABLE gestionale_auto.iva_movimenti_f24 (id BIGINT PRIMARY KEY)");
            st.execute("CREATE TABLE gestionale_auto.prima_nota (id BIGINT PRIMARY KEY, documento_id BIGINT, CONSTRAINT fk_reset_prima_nota_doc FOREIGN KEY (documento_id) REFERENCES gestionale_auto.admin_documenti(id))");
            st.execute("CREATE TABLE gestionale_auto.prima_nota_righe (id BIGINT PRIMARY KEY, prima_nota_id BIGINT)");
            st.execute("CREATE TABLE gestionale_auto.iva_operazioni_margine_eventi (id BIGINT PRIMARY KEY, operazione_id BIGINT)");
            st.execute("CREATE TABLE gestionale_auto.scadenze_generate (id BIGINT PRIMARY KEY, documento_id BIGINT, CONSTRAINT fk_reset_scadenza_doc FOREIGN KEY (documento_id) REFERENCES gestionale_auto.admin_documenti(id))");
            st.execute("CREATE TABLE gestionale_auto.iva_esempi_apprendimento (id BIGINT PRIMARY KEY, documento_id BIGINT)");
            st.execute("CREATE TABLE gestionale_auto.iva_regole_classificazione (id BIGINT PRIMARY KEY)");
            st.execute("CREATE TABLE gestionale_auto.admin_anagrafiche (id BIGINT PRIMARY KEY, denominazione VARCHAR(160))");
            st.execute("CREATE TABLE gestionale_auto.auto (id BIGINT PRIMARY KEY)");
            st.execute("CREATE TABLE gestionale_auto.utenti (id BIGINT PRIMARY KEY)");
            st.execute("CREATE TABLE gestionale_auto.configurazioni (id BIGINT PRIMARY KEY)");
            st.execute("CREATE TABLE gestionale_auto.users (id BIGINT PRIMARY KEY)");
            st.execute("CREATE TABLE gestionale_auto.iva_configurazioni (id BIGINT PRIMARY KEY)");
            st.execute("CREATE TABLE gestionale_auto.conti_contabili (id BIGINT PRIMARY KEY)");
            st.execute("CREATE TABLE gestionale_auto.causali_contabili (id BIGINT PRIMARY KEY)");
            st.execute("ALTER TABLE gestionale_auto.iva_operazioni_margine ADD documento_id BIGINT");
            st.execute("ALTER TABLE gestionale_auto.iva_operazioni_margine ADD auto_id BIGINT");
            st.execute("ALTER TABLE gestionale_auto.iva_operazioni_margine ADD CONSTRAINT fk_reset_margine_doc FOREIGN KEY (documento_id) REFERENCES gestionale_auto.admin_documenti(id)");
            st.execute("ALTER TABLE gestionale_auto.iva_operazioni_margine ADD CONSTRAINT fk_reset_margine_auto FOREIGN KEY (auto_id) REFERENCES gestionale_auto.auto(id)");
            st.execute("ALTER TABLE gestionale_auto.iva_operazioni_margine_eventi ADD CONSTRAINT fk_reset_margine_evento FOREIGN KEY (operazione_id) REFERENCES gestionale_auto.iva_operazioni_margine(id)");
            st.execute("ALTER TABLE gestionale_auto.iva_movimenti_f24 ADD liquidazione_id BIGINT");
            st.execute("ALTER TABLE gestionale_auto.iva_movimenti_f24 ADD CONSTRAINT fk_reset_f24_liquidazione FOREIGN KEY (liquidazione_id) REFERENCES gestionale_auto.iva_liquidazioni_periodiche(id)");
            st.execute("CREATE TABLE gestionale_auto.iva_regimi_veicoli (id BIGINT PRIMARY KEY, auto_id BIGINT NOT NULL, documento_acquisto_id BIGINT, CONSTRAINT fk_reset_regime_auto FOREIGN KEY (auto_id) REFERENCES gestionale_auto.auto(id), CONSTRAINT fk_reset_regime_doc FOREIGN KEY (documento_acquisto_id) REFERENCES gestionale_auto.admin_documenti(id))");
            st.execute("CREATE TABLE gestionale_auto.iva_riconciliazioni_acconti (id BIGINT PRIMARY KEY, riga_acconto_id BIGINT, riga_finale_id BIGINT, CONSTRAINT fk_reset_acconto_riga FOREIGN KEY (riga_acconto_id) REFERENCES gestionale_auto.iva_registrazioni_righe(id), CONSTRAINT fk_reset_finale_riga FOREIGN KEY (riga_finale_id) REFERENCES gestionale_auto.iva_registrazioni_righe(id))");
            st.execute("CREATE TABLE gestionale_auto.iva_prove_pagamento_documento (id BIGINT PRIMARY KEY, documento_id BIGINT NOT NULL, percorso_prova VARCHAR(500) NOT NULL, sha256_prova VARCHAR(64) NOT NULL)");
            st.execute("CREATE TABLE gestionale_auto.iva_operazioni_idempotenti (id BIGINT PRIMARY KEY, ambito VARCHAR(80), chiave VARCHAR(180))");
            st.execute("CREATE TABLE gestionale_auto.iva_liquidazioni_rettifiche (id BIGINT PRIMARY KEY, liquidazione_id BIGINT, CONSTRAINT fk_reset_rettifica_liq FOREIGN KEY (liquidazione_id) REFERENCES gestionale_auto.iva_liquidazioni_periodiche(id))");
            st.execute("CREATE TABLE gestionale_auto.iva_differimenti_trimestrali (id BIGINT PRIMARY KEY, liquidazione_id BIGINT, liquidazione_riscossione_id BIGINT, CONSTRAINT fk_reset_differimento_liq FOREIGN KEY (liquidazione_id) REFERENCES gestionale_auto.iva_liquidazioni_periodiche(id), CONSTRAINT fk_reset_differimento_rec FOREIGN KEY (liquidazione_riscossione_id) REFERENCES gestionale_auto.iva_liquidazioni_periodiche(id))");
            st.execute("CREATE TABLE gestionale_auto.iva_riconciliazioni_annuali (id BIGINT PRIMARY KEY, anno INT)");
            st.execute("CREATE TABLE gestionale_auto.iva_proposte_f24 (id BIGINT PRIMARY KEY, liquidazione_id BIGINT, CONSTRAINT fk_reset_proposta_liq FOREIGN KEY (liquidazione_id) REFERENCES gestionale_auto.iva_liquidazioni_periodiche(id))");
            st.execute("CREATE TABLE gestionale_auto.iva_proposte_f24_annuali (id BIGINT PRIMARY KEY, riconciliazione_id BIGINT, CONSTRAINT fk_reset_proposta_annua FOREIGN KEY (riconciliazione_id) REFERENCES gestionale_auto.iva_riconciliazioni_annuali(id))");
            st.execute("CREATE TABLE gestionale_auto.importazioni_zip_batch (id BIGINT PRIMARY KEY, hash_archivio VARCHAR(64))");
            st.execute("CREATE TABLE gestionale_auto.importazioni_zip_batch_voci (id BIGINT PRIMARY KEY, batch_id BIGINT, importazione_id BIGINT, CONSTRAINT fk_reset_batch FOREIGN KEY (batch_id) REFERENCES gestionale_auto.importazioni_zip_batch(id), CONSTRAINT fk_reset_batch_import FOREIGN KEY (importazione_id) REFERENCES gestionale_auto.importazioni_documentali(id))");
            st.execute("CREATE TABLE gestionale_auto.importazioni_zip_orphan_scan (id BIGINT PRIMARY KEY, operatore VARCHAR(150))");
        }
        service = new ResetFisicoDocumentiService(jdbc, dataSource, new ObjectMapper(), storage,
            new DataSourceTransactionManager(dataSource));
        ReflectionTestUtils.setField(service, "jwtSecret", SECRET);
    }

    @Test
    void nativeTableQualificationUsesTheActiveTiDbCatalogIncludingHyphens() {
        assertEquals("`gestionale-auto-prod`.`admin_documenti`",
            ResetFisicoDocumentiService.qualificaTabellaPerDatabase("MySQL", "gestionale-auto-prod", "admin_documenti"));
        assertEquals("gestionale_auto.admin_documenti",
            ResetFisicoDocumentiService.qualificaTabellaPerDatabase("H2", "RESET_TEST", "admin_documenti"));
        assertThrows(IllegalArgumentException.class,
            () -> ResetFisicoDocumentiService.qualificaTabellaPerDatabase("MySQL", "", "admin_documenti"));
        assertThrows(IllegalArgumentException.class,
            () -> ResetFisicoDocumentiService.qualificaTabellaPerDatabase("MySQL", "gestionale-auto-prod", "admin_documenti;DROP"));
    }

    @Test
    void backupContainsSnapshotsAndPrivateAttachmentBytesAndResetPreservesMasterData() throws Exception {
        jdbc.update("INSERT INTO gestionale_auto.admin_anagrafiche VALUES (1,'Fornitore')");
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (10,1,'REGISTRATO',NULL,'{\"snapshot\":true}')");
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti_allegati VALUES (20,10,'atto.pdf','r2:amministrazione/uuid/atto.pdf','790bde0887757b7ac9e967c7bc5279dd48376c6b9e687acd2e076f9c9cd14ffd')");
        jdbc.update("INSERT INTO gestionale_auto.importazioni_documentali VALUES (30,10,'REGISTRATA','fattura.xml','r2:amministrazione/uuid/fattura.xml','790bde0887757b7ac9e967c7bc5279dd48376c6b9e687acd2e076f9c9cd14ffd','{}')");
        jdbc.update("INSERT INTO gestionale_auto.iva_registrazioni VALUES (40,10)");
        jdbc.update("INSERT INTO gestionale_auto.iva_registrazioni_righe VALUES (50,40)");
        jdbc.update("INSERT INTO gestionale_auto.iva_registrazioni_eventi VALUES (60,40)");
        jdbc.update("INSERT INTO gestionale_auto.auto VALUES (1)");
        jdbc.update("INSERT INTO gestionale_auto.iva_regimi_veicoli VALUES (61,1,10)");
        jdbc.update("INSERT INTO gestionale_auto.iva_operazioni_margine VALUES (70,10,1)");
        jdbc.update("INSERT INTO gestionale_auto.iva_operazioni_margine_eventi VALUES (71,70)");
        jdbc.update("INSERT INTO gestionale_auto.iva_liquidazioni_periodiche VALUES (80)");
        jdbc.update("INSERT INTO gestionale_auto.iva_liquidazioni_margine_globale VALUES (81)");
        jdbc.update("INSERT INTO gestionale_auto.iva_movimenti_f24 VALUES (82,80)");
        jdbc.update("INSERT INTO gestionale_auto.iva_liquidazioni_rettifiche VALUES (83,80)");
        jdbc.update("INSERT INTO gestionale_auto.iva_differimenti_trimestrali VALUES (84,80,80)");
        jdbc.update("INSERT INTO gestionale_auto.iva_proposte_f24 VALUES (85,80)");
        jdbc.update("INSERT INTO gestionale_auto.iva_riconciliazioni_annuali VALUES (86,2026)");
        jdbc.update("INSERT INTO gestionale_auto.iva_proposte_f24_annuali VALUES (87,86)");
        jdbc.update("INSERT INTO gestionale_auto.iva_riconciliazioni_acconti VALUES (88,50,50)");
        jdbc.update("INSERT INTO gestionale_auto.iva_operazioni_idempotenti VALUES (89,'CONFERMA','chiave')");
        jdbc.update("INSERT INTO gestionale_auto.iva_prove_pagamento_documento VALUES (90,10,'r2:amministrazione/uuid/prova.pdf','790bde0887757b7ac9e967c7bc5279dd48376c6b9e687acd2e076f9c9cd14ffd')");
        jdbc.update("INSERT INTO gestionale_auto.importazioni_zip_batch VALUES (91,'hash-zip')");
        jdbc.update("INSERT INTO gestionale_auto.importazioni_zip_batch_voci VALUES (92,91,30)");
        jdbc.update("INSERT INTO gestionale_auto.importazioni_zip_orphan_scan VALUES (93,'admin')");
        jdbc.update("INSERT INTO gestionale_auto.iva_esempi_apprendimento VALUES (94,10)");
        jdbc.update("INSERT INTO gestionale_auto.utenti VALUES (1)");
        jdbc.update("INSERT INTO gestionale_auto.configurazioni VALUES (1)");
        jdbc.update("INSERT INTO gestionale_auto.users VALUES (1)");
        jdbc.update("INSERT INTO gestionale_auto.iva_configurazioni VALUES (1)");
        jdbc.update("INSERT INTO gestionale_auto.conti_contabili VALUES (1)");
        jdbc.update("INSERT INTO gestionale_auto.causali_contabili VALUES (1)");
        jdbc.update("INSERT INTO gestionale_auto.iva_regole_classificazione VALUES (1)");
        jdbc.update("INSERT INTO gestionale_auto.prima_nota VALUES (1,NULL)");
        jdbc.update("INSERT INTO gestionale_auto.prima_nota_righe VALUES (1,1)");
        when(storage.apriStream(anyString())).thenAnswer(inv -> new ByteArrayInputStream("file-fixture".getBytes(StandardCharsets.UTF_8)));
        doNothing().when(storage).eliminaStrict(anyString());

        Map<String, Object> preview = service.anteprima();
        String token = (String) preview.get("token");
        byte[] backup = service.backup(token);
        String zipContents = unzip(backup);
        assertTrue(zipContents.contains("snapshot"));
        assertTrue(zipContents.contains("Fornitore"));
        assertTrue(zipContents.contains("fattura.xml"));
        assertTrue(zipContents.contains("iva_registrazioni"));
        assertTrue(zipContents.contains("file-fixture"));
        assertTrue(zipContents.contains("versioneFormato"));
        assertTrue(zipContents.contains("integritaTabelle"));
        assertTrue(zipContents.contains("iva_regimi_veicoli"));
        String backupSha = service.hashBackup(backup);

        Map<String, Object> result = service.esegui("RESET FISICO DOCUMENTI", token, backupSha);
        assertEquals("COMPLETATO", result.get("esito"));
        @SuppressWarnings("unchecked")
        Map<String, Long> eliminati = (Map<String, Long>) result.get("conteggiEliminati");
        assertFalse(eliminati.containsKey("admin_anagrafiche"));
        assertFalse(eliminati.containsKey("iva_regole_classificazione"));
        assertEquals(0L, jdbc.queryForObject("SELECT COUNT(*) FROM gestionale_auto.admin_documenti", Long.class));
        assertEquals(0L, jdbc.queryForObject("SELECT COUNT(*) FROM gestionale_auto.admin_documenti_allegati", Long.class));
        assertEquals(0L, jdbc.queryForObject("SELECT COUNT(*) FROM gestionale_auto.importazioni_documentali", Long.class));
        assertEquals(0L, jdbc.queryForObject("SELECT COUNT(*) FROM gestionale_auto.iva_registrazioni", Long.class));
        assertEquals(0L, jdbc.queryForObject("SELECT COUNT(*) FROM gestionale_auto.iva_registrazioni_righe", Long.class));
        assertEquals(0L, jdbc.queryForObject("SELECT COUNT(*) FROM gestionale_auto.iva_registrazioni_eventi", Long.class));
        assertEquals(1L, jdbc.queryForObject("SELECT COUNT(*) FROM gestionale_auto.admin_anagrafiche", Long.class));
        assertEquals(1L, jdbc.queryForObject("SELECT COUNT(*) FROM gestionale_auto.auto", Long.class));
        assertEquals(1L, jdbc.queryForObject("SELECT COUNT(*) FROM gestionale_auto.utenti", Long.class));
        assertEquals(1L, jdbc.queryForObject("SELECT COUNT(*) FROM gestionale_auto.configurazioni", Long.class));
        for (String table : java.util.List.of("users", "iva_configurazioni", "conti_contabili", "causali_contabili",
                "iva_regole_classificazione", "prima_nota", "prima_nota_righe")) {
            assertEquals(1L, jdbc.queryForObject("SELECT COUNT(*) FROM gestionale_auto." + table, Long.class), table);
        }
        for (String table : java.util.List.of("iva_regimi_veicoli", "iva_operazioni_margine", "iva_operazioni_margine_eventi",
                "iva_liquidazioni_periodiche", "iva_liquidazioni_margine_globale", "iva_movimenti_f24",
                "iva_liquidazioni_rettifiche", "iva_differimenti_trimestrali", "iva_proposte_f24",
                "iva_proposte_f24_annuali", "iva_riconciliazioni_annuali", "iva_riconciliazioni_acconti",
                "iva_operazioni_idempotenti", "iva_prove_pagamento_documento", "importazioni_zip_batch",
                "importazioni_zip_batch_voci", "importazioni_zip_orphan_scan", "iva_esempi_apprendimento")) {
            assertEquals(0L, jdbc.queryForObject("SELECT COUNT(*) FROM gestionale_auto." + table, Long.class), table);
        }
        verify(storage, times(3)).eliminaStrict(anyString());
    }

    @Test
    void stalePreviewAndExpiredTokenAreRejected() throws Exception {
        String token = (String) service.anteprima().get("token");
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (1,NULL,'BOZZA',NULL,'{}')");
        assertThrows(ResponseStatusException.class, () -> service.backup(token));

        String freshToken = (String) service.anteprima().get("token");
        String encodedPayload = freshToken.split("\\.", 2)[0];
        String freshPayload = new String(java.util.Base64.getUrlDecoder().decode(encodedPayload), StandardCharsets.UTF_8);
        String expiredPayload = "1|" + freshPayload.split("\\|", 2)[1];
        String expiredToken = sign(expiredPayload);
        assertThrows(ResponseStatusException.class, () -> service.backup(expiredToken));
    }

    @Test
    void previewAndBackupProofAreInvalidatedWhenContentChangesWithoutCountChange() {
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (1,NULL,'REGISTRATO',NULL,'{\"v\":1}')");
        Map<String, Object> firstPreview = service.anteprima();
        byte[] firstBackup = service.backup((String) firstPreview.get("token"));
        String firstBackupSha = service.hashBackup(firstBackup);

        jdbc.update("UPDATE gestionale_auto.admin_documenti SET dati_estratti='{" + "\"v\":2" + "}' WHERE id=1");
        assertThrows(ResponseStatusException.class, () -> service.backup((String) firstPreview.get("token")));

        Map<String, Object> secondPreview = service.anteprima();
        assertThrows(ResponseStatusException.class, () ->
            service.esegui("RESET FISICO DOCUMENTI", (String) secondPreview.get("token"), firstBackupSha));
    }

    @Test
    void accountingLinksBlockResetAndMissingBackupBlocksExecution() {
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (10,NULL,'REGISTRATO',NULL,'{}')");
        jdbc.update("INSERT INTO gestionale_auto.prima_nota VALUES (1,10)");
        Map<String, Object> preview = service.anteprima();
        assertEquals(false, preview.get("resetConsentito"));
        assertTrue(((java.util.List<?>) preview.get("bloccanti")).stream().anyMatch(x -> x.toString().contains("prima_nota")));
        byte[] backup = service.backup((String) preview.get("token"));
        assertThrows(ResponseStatusException.class, () ->
            service.esegui("RESET FISICO DOCUMENTI", (String) preview.get("token"), service.hashBackup(backup)));
        assertThrows(ResponseStatusException.class, () ->
            service.esegui("RESET FISICO DOCUMENTI", (String) preview.get("token"), null));
    }

    @Test
    void unrelatedPrimaNotaRowsArePreservedAndDoNotBlockReset() {
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (10,NULL,'REGISTRATO',NULL,'{}')");
        jdbc.update("INSERT INTO gestionale_auto.prima_nota VALUES (1,NULL)");
        Map<String, Object> preview = service.anteprima();
        assertEquals(true, preview.get("resetConsentito"));
        byte[] backup = service.backup((String) preview.get("token"));
        Map<String, Object> result = service.esegui("RESET FISICO DOCUMENTI",
            (String) preview.get("token"), service.hashBackup(backup));
        assertEquals("COMPLETATO", result.get("esito"));
        assertEquals(0L, jdbc.queryForObject("SELECT COUNT(*) FROM gestionale_auto.admin_documenti", Long.class));
        assertEquals(1L, jdbc.queryForObject("SELECT COUNT(*) FROM gestionale_auto.prima_nota", Long.class));
    }

    @Test
    void unknownGeneratedDueDateForeignKeyBlocksReset() {
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (1,NULL,'REGISTRATO',NULL,'{}')");
        jdbc.update("INSERT INTO gestionale_auto.scadenze_generate VALUES (2,1)");
        Map<String, Object> preview = service.anteprima();
        assertEquals(false, preview.get("resetConsentito"));
        assertTrue(((java.util.List<?>) preview.get("bloccanti")).stream()
            .anyMatch(x -> x.toString().contains("FK_NON_GESTITA:scadenze_generate.documento_id=1")));
    }

    @Test
    void secondExecutionWithFreshZeroPreviewIsSafeNoOpEvenWhenMasterDataRemain() {
        jdbc.update("INSERT INTO gestionale_auto.admin_anagrafiche VALUES (1,'Fornitore preservato')");
        jdbc.update("INSERT INTO gestionale_auto.iva_regole_classificazione VALUES (1)");
        byte[] backup = service.backup(null);
        Map<String, Object> preview = service.anteprima();
        Map<String, Object> result = service.esegui("RESET FISICO DOCUMENTI",
            (String) preview.get("token"), service.hashBackup(backup));
        assertEquals("NO_OP", result.get("esito"));
    }

    @Test
    void queueMetadataWithoutStoredObjectIsExplicitlyListedInBackup() throws Exception {
        jdbc.update("INSERT INTO gestionale_auto.importazioni_documentali VALUES (1,NULL,'ERRORE','errore.xml',NULL,NULL,'{}')");
        Map<String, Object> preview = service.anteprima();
        byte[] backup = service.backup((String) preview.get("token"));
        String contents = unzip(backup);
        assertTrue(contents.contains("PERCORSO_ASSENTE_BLOCCANTE"));
        assertFalse(service.backupCompleto(backup));
        verify(storage, never()).apriStream(anyString());
    }

    @Test
    void missingPrivateXmlIsListedInBackupAndPreventsReset() throws Exception {
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (1,NULL,'REGISTRATO',NULL,'{}')");
        jdbc.update("INSERT INTO gestionale_auto.importazioni_documentali VALUES (2,1,'DA_REVISIONARE','missing.xml','r2:amministrazione/00000000-0000-0000-0000-000000000001/missing.xml',NULL,'{}')");
        when(storage.apriStream(anyString())).thenThrow(new java.io.IOException("not found"));

        Map<String, Object> preview = service.anteprima();
        byte[] backup = service.backup((String) preview.get("token"));
        assertTrue(unzip(backup).contains("NON_LEGGIBILE_BLOCCANTE"));
        assertFalse(service.backupCompleto(backup));
        assertThrows(ResponseStatusException.class, () -> service.esegui(
            "RESET FISICO DOCUMENTI", (String) preview.get("token"), service.hashBackup(backup)));
    }

    @Test
    void storageRetryRefusesAnObjectStillReferencedByImportQueue() throws Exception {
        String path = "r2:amministrazione/00000000-0000-0000-0000-000000000002/still-referenced.xml";
        jdbc.update("INSERT INTO gestionale_auto.importazioni_documentali VALUES (2,NULL,'ERRORE','still-referenced.xml','" + path + "',NULL,'{}')");
        java.lang.reflect.Method method = ResetFisicoDocumentiService.class.getDeclaredMethod("tokenStorage", java.util.List.class);
        method.setAccessible(true);
        String token = (String) method.invoke(service, java.util.List.of(path));

        assertThrows(ResponseStatusException.class, () -> service.retryStorage(null, token));
        verify(storage, never()).eliminaStrict(anyString());
    }

    @Test
    void storageOrphanCanBeRetriedWithSignedToken() throws Exception {
        String path = "r2:amministrazione/00000000-0000-0000-0000-000000000001/orphan.xml";
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (1,NULL,'BOZZA',NULL,'{}')");
        jdbc.update("INSERT INTO gestionale_auto.importazioni_documentali VALUES (2,1,'DA_REVISIONARE','orphan.xml','" + path + "','bf92a04e60b4b2362d45490e5142e47b687c2ebb5898da6bc71b697602016e6e','{}')");
        when(storage.apriStream(anyString())).thenAnswer(inv -> new ByteArrayInputStream("xml".getBytes(StandardCharsets.UTF_8)));
        org.mockito.Mockito.doThrow(new java.io.IOException("storage unavailable"))
            .doNothing().when(storage).eliminaStrict(path);

        Map<String, Object> preview = service.anteprima();
        byte[] backup = service.backup((String) preview.get("token"));
        Map<String, Object> result = service.esegui("RESET FISICO DOCUMENTI",
            (String) preview.get("token"), service.hashBackup(backup));
        assertEquals("COMPLETATO_CON_ORFANI", result.get("esito"));
        assertEquals(java.util.List.of(path), result.get("storageOrfani"));

        @SuppressWarnings("unchecked")
        Map<String, Object> retried = service.retryStorage(null,
            (String) result.get("retryStorageToken"));
        assertEquals(java.util.List.of(path), retried.get("storageEliminati"));
        assertTrue(((java.util.List<?>) retried.get("storageOrfani")).isEmpty());
    }

    @Test
    void previewTokenAndBackupProofAreBoundToTheAdministratorUsername() throws Exception {
        var original = org.springframework.security.core.context.SecurityContextHolder.getContext();
        try {
            var first = org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
            first.setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken("vecto-admin", "test"));
            org.springframework.security.core.context.SecurityContextHolder.setContext(first);
            String previewToken = (String) service.anteprima().get("token");
            byte[] backup = service.backup(previewToken);
            String backupSha = service.hashBackup(backup);

            var second = org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
            second.setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken("other-admin", "test"));
            org.springframework.security.core.context.SecurityContextHolder.setContext(second);
            assertThrows(ResponseStatusException.class, () -> service.backup(previewToken));
            assertThrows(ResponseStatusException.class, () ->
                service.esegui("RESET FISICO DOCUMENTI", previewToken, backupSha));
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.setContext(original);
        }
    }


    @Test
    void confirmedQueueWithoutTemporaryObjectIsCompleteOnlyWithVerifiedXmlSnapshot() throws Exception {
        String xmlSnapshot = "{\"xmlCompleto\":{\"FatturaElettronica\":{\"FatturaElettronicaBody\":{}}}}";
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (10,NULL,'REGISTRATO',NULL,?)", xmlSnapshot);
        jdbc.update("INSERT INTO gestionale_auto.importazioni_documentali VALUES (20,10,'REGISTRATA','invoice.xml',NULL,NULL,'{}')");
        Map<String,Object> preview = service.anteprima();
        @SuppressWarnings("unchecked") Map<String,Object> diagnostic = (Map<String,Object>) preview.get("diagnosticaStorage");
        assertEquals(1L, diagnostic.get("eccezioniEsplicite"));
        assertEquals(0L, diagnostic.get("mancanti"));
        byte[] backup = service.backup((String) preview.get("token"));
        assertTrue(service.backupCompleto(backup), unzip(backup));
        assertTrue(unzip(backup).contains("ECCEZIONE_DB_VERIFICATO"));
    }

    @Test
    void legacySupabaseAttachmentMissingWithoutEquivalentDbContentBlocksBackup() throws Exception {
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (10,NULL,'REGISTRATO',NULL,'{}')");
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti_allegati VALUES (20,10,'legacy.pdf','amministrazione/00000000-0000-0000-0000-000000000001/legacy.pdf','790bde0887757b7ac9e967c7bc5279dd48376c6b9e687acd2e076f9c9cd14ffd')");
        when(storage.apriStream(anyString())).thenThrow(new java.io.IOException("HTTP 404"));
        Map<String,Object> preview = service.anteprima();
        byte[] backup = service.backup((String) preview.get("token"));
        assertFalse(service.backupCompleto(backup));
        assertTrue(unzip(backup).contains("NON_LEGGIBILE_BLOCCANTE"));
    }

    @Test
    void r2AttachmentWithMatchingRawBytesHashIsIncluded() throws Exception {
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (10,NULL,'REGISTRATO',NULL,'{}')");
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti_allegati VALUES (20,10,'r2.pdf','r2:amministrazione/00000000-0000-0000-0000-000000000001/r2.pdf','790bde0887757b7ac9e967c7bc5279dd48376c6b9e687acd2e076f9c9cd14ffd')");
        when(storage.apriStream(anyString())).thenAnswer(inv -> new ByteArrayInputStream("file-fixture".getBytes(StandardCharsets.UTF_8)));
        Map<String,Object> preview = service.anteprima();
        byte[] backup = service.backup((String) preview.get("token"));
        assertTrue(service.backupCompleto(backup));
        assertTrue(unzip(backup).contains("PRESENTE_VERIFICATO"));
    }

    @Test
    void mismatchedAttachmentHashRemainsBlockingEvenWhenXmlSnapshotExists() throws Exception {
        String xmlSnapshot = "{\"xmlCompleto\":{\"FatturaElettronica\":{\"FatturaElettronicaBody\":{}}}}";
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (10,NULL,'REGISTRATO',NULL,?)", xmlSnapshot);
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti_allegati VALUES (20,10,'invoice.xml','r2:amministrazione/00000000-0000-0000-0000-000000000001/invoice.xml','0000000000000000000000000000000000000000000000000000000000000000')");
        when(storage.apriStream(anyString())).thenAnswer(inv -> new ByteArrayInputStream("file-fixture".getBytes(StandardCharsets.UTF_8)));
        Map<String,Object> preview = service.anteprima();
        byte[] backup = service.backup((String) preview.get("token"));
        assertFalse(service.backupCompleto(backup));
        assertTrue(unzip(backup).contains("HASH_DISCORDANTE_BLOCCANTE"));
    }



    @Test
    void legacyUnreliableAttachmentHashRemainsBlockingEvenWithXmlSnapshot() throws Exception {
        String xmlSnapshot = "{\"xmlCompleto\":{\"FatturaElettronica\":{\"FatturaElettronicaBody\":{}}}}";
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (10,NULL,'REGISTRATO',NULL,?)", xmlSnapshot);
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti_allegati VALUES (20,10,'invoice.xml','r2:amministrazione/00000000-0000-0000-0000-000000000001/invoice.xml','legacy-hash')");
        when(storage.apriStream(anyString())).thenAnswer(inv -> new ByteArrayInputStream("file-fixture".getBytes(StandardCharsets.UTF_8)));
        Map<String,Object> preview = service.anteprima();
        byte[] backup = service.backup((String) preview.get("token"));
        assertFalse(service.backupCompleto(backup), unzip(backup));
        assertTrue(unzip(backup).contains("HASH_ATTESO_NON_AFFIDABILE_BLOCCANTE"));
    }

    @Test
    void xmlSnapshotCannotSubstituteForMissingOrMismatchedPdfAttachment() throws Exception {
        String xmlSnapshot = "{\"xmlCompleto\":{\"FatturaElettronica\":{\"FatturaElettronicaBody\":{}}}}";
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (10,NULL,'REGISTRATO',NULL,?)", xmlSnapshot);
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti_allegati VALUES (20,10,'invoice.pdf','r2:amministrazione/00000000-0000-0000-0000-000000000001/invoice.pdf','0000000000000000000000000000000000000000000000000000000000000000')");
        when(storage.apriStream(anyString())).thenAnswer(inv -> new ByteArrayInputStream("file-fixture".getBytes(StandardCharsets.UTF_8)));
        Map<String,Object> preview = service.anteprima();
        byte[] backup = service.backup((String) preview.get("token"));
        assertFalse(service.backupCompleto(backup));
        assertTrue(unzip(backup).contains("HASH_DISCORDANTE_BLOCCANTE"));
    }

    @Test
    void mismatchedUniqueAttachmentHashRemainsBlocking() throws Exception {
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (10,NULL,'REGISTRATO',NULL,'{}')");
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti_allegati VALUES (20,10,'unique.pdf','r2:amministrazione/00000000-0000-0000-0000-000000000001/unique.pdf','0000000000000000000000000000000000000000000000000000000000000000')");
        when(storage.apriStream(anyString())).thenAnswer(inv -> new ByteArrayInputStream("file-fixture".getBytes(StandardCharsets.UTF_8)));
        Map<String,Object> preview = service.anteprima();
        byte[] backup = service.backup((String) preview.get("token"));
        assertFalse(service.backupCompleto(backup));
        assertTrue(unzip(backup).contains("HASH_DISCORDANTE_BLOCCANTE"));
    }

    @Test
    void missingPaymentProofAlwaysBlocksWithoutEquivalentEvidence() throws Exception {
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (10,NULL,'REGISTRATO',NULL,'{}')");
        jdbc.update("INSERT INTO gestionale_auto.iva_prove_pagamento_documento VALUES (90,10,'r2:amministrazione/00000000-0000-0000-0000-000000000001/proof.pdf','790bde0887757b7ac9e967c7bc5279dd48376c6b9e687acd2e076f9c9cd14ffd')");
        when(storage.apriStream(anyString())).thenThrow(new java.io.IOException("not found"));
        Map<String,Object> preview = service.anteprima();
        byte[] backup = service.backup((String) preview.get("token"));
        assertFalse(service.backupCompleto(backup));
        assertTrue(unzip(backup).contains("NON_LEGGIBILE_BLOCCANTE"));
    }

    @Test
    void diagnosticCountsAreTypedAndNeverExposeStoragePathsOrOriginalNames() throws Exception {
        jdbc.update("INSERT INTO gestionale_auto.importazioni_documentali VALUES (1,NULL,'ERRORE','private-name.xml',NULL,NULL,'{}')");
        Map<String,Object> preview = service.anteprima();
        @SuppressWarnings("unchecked") Map<String,Object> diagnostic = (Map<String,Object>) preview.get("diagnosticaStorage");
        assertEquals(1L, diagnostic.get("attesi"));
        assertTrue(diagnostic.toString().contains("importazioni_documentali"));
        assertFalse(diagnostic.toString().contains("private-name.xml"));
        assertFalse(diagnostic.toString().contains("percorso_storage"));
        assertFalse(diagnostic.toString().contains("amministrazione/"));
    }

    @Test
    void productionLike577QueueAnd102VerifiedAttachmentsAreCompleteWithExplicitExceptions() throws Exception {
        String snapshot = "{\"xmlCompleto\":{\"FatturaElettronica\":{\"FatturaElettronicaBody\":{\"DatiGeneraliDocumento\":{\"Numero\":\"TEST-1\"}}}}}";
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (1,NULL,'REGISTRATO',NULL,?)", snapshot);
        for (int documentId = 2; documentId <= 106; documentId++) {
            jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (?,?,?,?,?)",
                documentId, null, "REGISTRATO", null, "{}");
        }
        assertEquals(106L, jdbc.queryForObject("SELECT COUNT(*) FROM gestionale_auto.admin_documenti", Long.class));

        when(storage.apriStream(anyString())).thenAnswer(invocation -> {
            String path = invocation.getArgument(0);
            if (path.endsWith("ignored-unreadable.xml")) throw new java.io.IOException("HTTP 404");
            String payload = "synthetic-original:" + path + (path.endsWith("attachment-1.pdf") ? "x".repeat(24000) : "");
            return new ByteArrayInputStream(payload.getBytes(StandardCharsets.UTF_8));
        });

        for (int id = 1; id <= 102; id++) {
            String path = "r2:amministrazione/00000000-0000-0000-0000-000000000001/attachment-" + id + ".pdf";
            String bytes = "synthetic-original:" + path + (id == 1 ? "x".repeat(24000) : "");
            jdbc.update("INSERT INTO gestionale_auto.admin_documenti_allegati VALUES (?,?,?,?,?)",
                id, 1, "attachment-" + id + ".pdf", path, sha256(bytes));
        }

        long id = 1;
        for (int n = 0; n < 101; n++, id++) {
            jdbc.update("INSERT INTO gestionale_auto.importazioni_documentali VALUES (?,?,?,?,?,?,?)",
                id, 1, "IGNORATA", "ignored-existing-" + id + ".xml", null, null, "{}");
        }
        jdbc.update("INSERT INTO gestionale_auto.importazioni_documentali VALUES (?,?,?,?,?,?,?)",
            id++, 1, "DA_REVISIONARE", "review.xml", null, null, "{}");
        for (int n = 0; n < 424; n++, id++) {
            jdbc.update("INSERT INTO gestionale_auto.importazioni_documentali VALUES (?,?,?,?,?,?,?)",
                id, 1, "ERRORE", "error-" + id + ".xml", null, null, "{}");
        }
        String ignoredPath = "r2:amministrazione/00000000-0000-0000-0000-000000000001/ignored-unreadable.xml";
        jdbc.update("INSERT INTO gestionale_auto.importazioni_documentali VALUES (?,?,?,?,?,?,?)",
            id++, 1, "IGNORATA", "ignored.xml", ignoredPath, null, "{}");
        for (int n = 0; n < 50; n++, id++) {
            jdbc.update("INSERT INTO gestionale_auto.importazioni_documentali VALUES (?,?,?,?,?,?,?)",
                id, 1, "ARCHIVIATA", "archived-" + id + ".xml", null, null, "{}");
        }
        assertEquals(577L, id - 1);

        Map<String,Object> preview = service.anteprima();
        @SuppressWarnings("unchecked")
        Map<String,Object> diagnostic = (Map<String,Object>) preview.get("diagnosticaStorage");
        assertEquals(106L, jdbc.queryForObject("SELECT COUNT(*) FROM gestionale_auto.admin_documenti", Long.class));
        assertEquals(102L, jdbc.queryForObject("SELECT COUNT(*) FROM gestionale_auto.admin_documenti_allegati", Long.class));
        assertEquals(577L, jdbc.queryForObject("SELECT COUNT(*) FROM gestionale_auto.importazioni_documentali", Long.class));
        @SuppressWarnings("unchecked")
        Map<String,Map<String,Long>> byQueueState = (Map<String,Map<String,Long>>) diagnostic.get("perStatoDocumentoCoda");
        assertEquals(50L, byQueueState.get("ARCHIVIATA").values().stream().mapToLong(Long::longValue).sum());
        assertEquals(1L, byQueueState.get("DA_REVISIONARE").values().stream().mapToLong(Long::longValue).sum());
        assertEquals(424L, byQueueState.get("ERRORE").values().stream().mapToLong(Long::longValue).sum());
        assertEquals(102L, byQueueState.get("IGNORATA").values().stream().mapToLong(Long::longValue).sum());
        assertEquals(0L, byQueueState.getOrDefault("REGISTRATA", Map.of()).values().stream().mapToLong(Long::longValue).sum());
        assertEquals(679L, diagnostic.get("attesi"));
        assertEquals(102L, diagnostic.get("presentiVerificati"));
        @SuppressWarnings("unchecked")
        java.util.List<Map<String,Object>> exceptionGroups =
            (java.util.List<Map<String,Object>>) diagnostic.get("eccezioniPerCategoriaStatoTabella");
        assertEquals(576L, exceptionGroups.stream()
            .filter(group -> "ASSENTE_STORICO_CON_EQUIVALENTE_DB".equals(group.get("categoria")))
            .mapToLong(group -> ((Number) group.get("conteggio")).longValue()).sum());
        assertEquals(1L, exceptionGroups.stream()
            .filter(group -> "NON_LEGGIBILE_CON_SNAPSHOT_XML_COMPLETO".equals(group.get("categoria")))
            .mapToLong(group -> ((Number) group.get("conteggio")).longValue()).sum());
        assertEquals(577L, diagnostic.get("eccezioniEsplicite"));
        assertEquals(0L, diagnostic.get("mancanti"));
        assertEquals(0L, diagnostic.get("nonLeggibili"));
        assertTrue(((java.util.List<?>) diagnostic.get("bloccanti")).isEmpty());

        byte[] backup = service.backup((String) preview.get("token"));
        assertTrue(service.backupCompleto(backup), unzip(backup));
        String contents = unzip(backup);
        assertTrue(contents.contains("\"backupCompleto\""), contents);
        assertTrue(contents.contains("NON_LEGGIBILE_CON_SNAPSHOT_XML_COMPLETO"), contents);
        assertTrue(contents.contains("ASSENTE_STORICO_CON_EQUIVALENTE_DB"), contents);
        assertTrue(contents.contains("hashOriginali"), contents);
        assertTrue(contents.contains("hashSnapshot"), contents);
    }

    @Test
    void missingQueueXmlWithVerifiedEquivalentAttachmentHashIsRecoverableWithoutDbSnapshot() throws Exception {
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (10,NULL,'REGISTRATO',NULL,'{}')");
        String attachmentPath = "r2:amministrazione/00000000-0000-0000-0000-000000000001/source.xml";
        String bytes = "file-fixture";
        String hash = sha256(bytes);
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti_allegati VALUES (20,10,'source.xml',?,?)", attachmentPath, hash);
        jdbc.update("INSERT INTO gestionale_auto.importazioni_documentali VALUES (30,10,'ERRORE','missing.xml',NULL,?,'{}')", hash);
        when(storage.apriStream(anyString())).thenAnswer(inv -> new ByteArrayInputStream(bytes.getBytes(StandardCharsets.UTF_8)));
        Map<String,Object> preview = service.anteprima();
        byte[] backup = service.backup((String) preview.get("token"));
        assertTrue(service.backupCompleto(backup), unzip(backup));
        assertTrue(unzip(backup).contains("ASSENTE_CON_EQUIVALENTE_HASH_VERIFICATO"));
    }

    @Test
    void truncatedQueueXmlSnapshotRemainsBlocking() throws Exception {
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (10,NULL,'REGISTRATO',NULL,'{\"_truncated\":true,\"xmlCompleto\":{\"FatturaElettronica\":{}}}')");
        jdbc.update("INSERT INTO gestionale_auto.importazioni_documentali VALUES (30,10,'ERRORE','missing.xml',NULL,NULL,'{}')");
        Map<String,Object> preview = service.anteprima();
        byte[] backup = service.backup((String) preview.get("token"));
        assertFalse(service.backupCompleto(backup));
        assertTrue(unzip(backup).contains("PERCORSO_ASSENTE_BLOCCANTE"));
    }

    @Test
    void ignoredQueueWithoutCompleteXmlSnapshotRemainsBlockingEvenWithEquivalentHash() throws Exception {
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (10,NULL,'REGISTRATO',NULL,'{}')");
        String attachmentPath = "r2:amministrazione/00000000-0000-0000-0000-000000000001/known.pdf";
        String hash = sha256("file-fixture");
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti_allegati VALUES (20,10,'known.pdf',?,?)", attachmentPath, hash);
        jdbc.update("INSERT INTO gestionale_auto.importazioni_documentali VALUES (30,10,'IGNORATA','ignored.xml',NULL,?,'{}')", hash);
        when(storage.apriStream(anyString())).thenAnswer(inv -> new ByteArrayInputStream("file-fixture".getBytes(StandardCharsets.UTF_8)));
        Map<String,Object> preview = service.anteprima();
        @SuppressWarnings("unchecked")
        Map<String,Object> diagnostic = (Map<String,Object>) preview.get("diagnosticaStorage");
        assertEquals(1L, diagnostic.get("mancanti"));
        assertFalse(((java.util.List<?>) diagnostic.get("bloccanti")).isEmpty());
        byte[] backup = service.backup((String) preview.get("token"));
        assertFalse(service.backupCompleto(backup));
        assertTrue(unzip(backup).contains("PERCORSO_ASSENTE_BLOCCANTE"));
    }

    @Test
    void missingUniquePdfAttachmentRemainsBlockingEvenWithXmlSnapshot() throws Exception {
        String snapshot = "{\"xmlCompleto\":{\"FatturaElettronica\":{\"FatturaElettronicaBody\":{}}}}";
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti VALUES (10,NULL,'REGISTRATO',NULL,?)", snapshot);
        jdbc.update("INSERT INTO gestionale_auto.admin_documenti_allegati VALUES (20,10,'atto.pdf',NULL,NULL)");
        Map<String,Object> preview = service.anteprima();
        byte[] backup = service.backup((String) preview.get("token"));
        assertFalse(service.backupCompleto(backup));
        assertTrue(unzip(backup).contains("PERCORSO_ASSENTE_BLOCCANTE"));
    }

    @Test
    void productionBackupEndpointPathWritesManifestAndCompletionProofDirectlyToOutputStream() throws Exception {
        Map<String,Object> preview = service.anteprima();
        String previewToken = (String) preview.get("token");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        service.backupTo(previewToken, output);
        byte[] zipBytes = output.toByteArray();
        boolean manifest = false;
        String proof = "";
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipBytes), StandardCharsets.UTF_8)) {
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String value = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                if ("manifest.json".equals(entry.getName())) manifest = value.contains("fingerprintDati");
                if ("complete.marker".equals(entry.getName()) && value.startsWith("VECTO-BACKUP-COMPLETE|"))
                    proof = value.substring("VECTO-BACKUP-COMPLETE|".length()).trim();
            }
        }
        assertTrue(manifest);
        assertFalse(proof.isBlank());
        assertEquals(2, proof.split("\\.").length);
    }

    @Test
    void backupWithoutPreviewTokenGeneratesServerSidePreviewAndCompletionProof() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        service.backupTo(null, output);
        boolean manifest = false;
        String proof = "";
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(output.toByteArray()), StandardCharsets.UTF_8)) {
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String value = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                if ("manifest.json".equals(entry.getName())) manifest = value.contains("fingerprintDati");
                if ("complete.marker".equals(entry.getName()) && value.startsWith("VECTO-BACKUP-COMPLETE|"))
                    proof = value.substring("VECTO-BACKUP-COMPLETE|".length()).trim();
            }
        }
        assertTrue(manifest);
        assertFalse(proof.isBlank());
        assertEquals(2, proof.split("\\\\.").length);
    }

    @Test
    void inProcessBackupProofCacheIsBoundedToOneHundredEntries() throws Exception {
        java.lang.reflect.Method register = ResetFisicoDocumentiService.class
            .getDeclaredMethod("registraBackupProof", String.class, String.class);
        register.setAccessible(true);
        for (int i = 0; i < 101; i++) {
            register.invoke(service, "synthetic-proof-" + i, "synthetic-fingerprint");
        }
        java.lang.reflect.Field field = ResetFisicoDocumentiService.class.getDeclaredField("backupProofs");
        field.setAccessible(true);
        Map<?,?> proofs = (Map<?,?>) field.get(service);
        assertEquals(100, proofs.size());
    }

    @Test
    void preservedTablesFingerprintIsStableWithResultSetStreaming() throws Exception {
        java.lang.reflect.Method fingerprint = ResetFisicoDocumentiService.class.getDeclaredMethod("hashPreservati");
        fingerprint.setAccessible(true);
        assertEquals(fingerprint.invoke(service), fingerprint.invoke(service));
    }

    private String unzip(byte[] bytes) throws Exception {
        StringBuilder all = new StringBuilder();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8)) {
            var entry = zip.getNextEntry();
            while (entry != null) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                out.write(zip.readAllBytes());
                all.append(out.toString(StandardCharsets.UTF_8));
                entry = zip.getNextEntry();
            }
        }
        return all.toString();
    }

    private String sha256(String value) throws Exception {
        return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
            .digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    private String shaCounts(Map<String, Long> counts) throws Exception {
        return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
            .digest(counts.toString().getBytes(StandardCharsets.UTF_8)));
    }

    private String sign(String payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String encoded = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        return encoded + "." + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
    }
}