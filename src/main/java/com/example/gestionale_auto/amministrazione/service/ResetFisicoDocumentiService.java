package com.example.gestionale_auto.amministrazione.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonGenerator;
import org.springframework.jdbc.core.ColumnMapRowMapper;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import javax.sql.DataSource;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.InputStream;
import java.io.FilterOutputStream;
import java.security.MessageDigest;
import java.util.zip.CRC32;
import java.security.DigestOutputStream;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.util.concurrent.ConcurrentHashMap;
import java.nio.charset.StandardCharsets;
import javax.crypto.Mac;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import java.security.SecureRandom;
import javax.crypto.spec.SecretKeySpec;

@Service
@RequiredArgsConstructor
@Slf4j
public class ResetFisicoDocumentiService {
    private static final String SCHEMA = "gestionale_auto"; // Fallback H2 legacy; MySQL/TiDB usa Connection.getCatalog().
    private static final long TOKEN_TTL_SECONDS = 300;
    private static final long BACKUP_PROOF_TTL_SECONDS = 1800;
    private static final int MAX_BACKUP_PROOFS_IN_PROCESS = 100;
    private static final String CONFERMA = "RESET FISICO DOCUMENTI";
    // Ordine FK: figli prima dei parent. Regimi veicolo eliminati, veicoli preservati.
    private static final List<String> RESET_TABLES = List.of(
        "iva_riconciliazioni_acconti", "iva_prove_pagamento_documento", "iva_operazioni_idempotenti",
        "iva_registrazioni_eventi", "iva_registrazioni_righe", "iva_regimi_veicoli", "iva_registrazioni",
        "iva_operazioni_margine_eventi", "iva_operazioni_margine", "iva_movimenti_f24",
        "iva_liquidazioni_rettifiche", "iva_differimenti_trimestrali", "iva_proposte_f24_annuali",
        "iva_proposte_f24", "iva_riconciliazioni_annuali", "iva_liquidazioni_margine_globale",
        "iva_liquidazioni_periodiche", "importazioni_zip_batch_voci", "importazioni_zip_batch",
        "importazioni_zip_orphan_scan", "iva_esempi_apprendimento", "admin_documenti_allegati",
        "importazioni_documentali", "admin_documenti"
    );
    // Prima nota resta fuori ambito: i riferimenti effettivi ai documenti sono bloccanti.
    private static final List<String> BLOCKER_TABLES = List.of("prima_nota", "prima_nota_righe");
    private static final List<String> PRESERVED_TABLES = List.of(
        "auto", "users", "utenti", "configurazioni", "iva_configurazioni", "iva_regole_classificazione",
        "admin_anagrafiche", "conti_contabili", "causali_contabili", "prima_nota", "prima_nota_righe"
    );
    private static final List<String> BACKUP_TABLES = new ArrayList<>() {{
        add("admin_documenti_allegati");
        add("importazioni_documentali");
        add("iva_prove_pagamento_documento");
        for (String table : RESET_TABLES) {
            if (!Set.of("admin_documenti_allegati", "importazioni_documentali", "iva_prove_pagamento_documento").contains(table)) add(table);
        }
        add("admin_anagrafiche");
    }};

    private final JdbcTemplate jdbc;
    private final DataSource dataSource;
    private final ObjectMapper mapper;
    private final StorageDocumentiService storage;
    private final PlatformTransactionManager transactionManager;

    @Value("${jwt.secret:}")
    private String jwtSecret;
    private record BackupProof(String username, String fingerprint, long expiresAt) {}
    private final Map<String, BackupProof> backupProofs = new ConcurrentHashMap<>();

    public Map<String, Object> anteprima() {
        Map<String, Long> counts = conteggi();
        List<String> blockers = blocchiContabili();
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("conteggi", counts);
        response.put("bloccanti", blockers);
        response.put("diagnosticaStorage", diagnosticaStorage());
        response.put("scadenzaToken", Instant.now().plusSeconds(TOKEN_TTL_SECONDS).toString());
        response.put("token", token(counts));
        response.put("resetConsentito", blockers.isEmpty());
        response.put("preservati", List.of("veicoli", "utenti", "configurazioni e regole IVA", "conti e causali", "prima nota", "anagrafiche"));
        return response;
    }

    /** Adapter byte[] package-private usato solo dai test; l'endpoint non passa da questo metodo. */
    byte[] backup(String previewToken) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        BackupGeneration generated = generaBackup(previewToken, bytes, false);
        byte[] result = bytes.toByteArray();
        if (generated.completo()) {
            registraBackupProof(chiaveBackup(sha256Bytes(result)), generated.fingerprint());
        }
        return result;
    }

    /** Streaming HTTP: la prova HMAC viene generata e scritta nel marker solo dopo la verifica di completezza. */
    public void backupTo(String previewToken, OutputStream output) {
        BackupGeneration generated = generaBackup(previewToken, output, true);
        if (!generated.completo() || generated.proofToken() == null) {
            log.warn("VECTO_BACKUP_INCOMPLETE actor={} fileStates={} missingTables={}",
                attore(), generated.diagnostica(),
                RESET_TABLES.stream().filter(t -> !tabellaEsiste(t)).toList());
        } else {
            registraBackupProof(chiaveBackup(generated.proofToken()), generated.fingerprint());
        }
    }

    private void registraBackupProof(String key, String fingerprint) {
        long now = Instant.now().getEpochSecond();
        backupProofs.entrySet().removeIf(entry -> entry.getValue().expiresAt() <= now);
        if (backupProofs.size() >= MAX_BACKUP_PROOFS_IN_PROCESS) {
            String oldest = backupProofs.entrySet().stream()
                .min(Comparator.comparingLong(entry -> entry.getValue().expiresAt()))
                .map(Map.Entry::getKey).orElse(null);
            if (oldest != null) backupProofs.remove(oldest);
        }
        backupProofs.put(key, new BackupProof(attore(), fingerprint, now + BACKUP_PROOF_TTL_SECONDS));
    }

    private record BackupGeneration(boolean completo, String fingerprint, Map<String,Object> diagnostica, String proofToken) {}
    private record StreamCopy(String sha256, long bytes) {}

    private String creaBackupProofToken(String fingerprint) {
        long expires = Instant.now().plusSeconds(BACKUP_PROOF_TTL_SECONDS).getEpochSecond();
        String payload = "v2|" + expires + "|" + attore() + "|" + fingerprint + "|" + UUID.randomUUID();
        String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        return encoded + "." + firma(payload);
    }

    private BackupGeneration generaBackup(String previewToken, OutputStream output, boolean proofStream) {
        Map<String, Long> counts = conteggi();
        String fingerprintPrima = sha256(counts.toString() + "|" + hashDati());
        // Compatibilità con il frontend live precedente: in assenza di previewToken
        // viene creato un token breve server-side, comunque legato ad admin e fingerprint.
        String effectivePreviewToken = previewToken == null || previewToken.isBlank()
            ? token(counts) : previewToken;
        verificaToken(effectivePreviewToken, counts, fingerprintPrima);
        List<Map<String, Object>> fileManifest = new ArrayList<>();
        Set<String> verifiedStorageHashes = new HashSet<>();
        boolean backupCompletoCalcolato = false;
        String finalProofToken = null;
        Map<String, List<Map<String, Object>>> righeTabelle = new LinkedHashMap<>();
        if (tabellaEsiste("admin_documenti"))
            righeTabelle.put("admin_documenti", jdbc.queryForList("SELECT * FROM " + q("admin_documenti")));
        try {
            try (ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
                Map<String, Object> manifest = new LinkedHashMap<>();
                manifest.put("versioneFormato", 2);
                manifest.put("creatoIl", Instant.now().toString());
                manifest.put("catalogoDatabase", catalogoManifest());
                manifest.put("fingerprintDati", fingerprintPrima);
                manifest.put("conteggi", counts);
                manifest.put("tabelle", new LinkedHashMap<>());
                Map<String, Object> integritaTabelle = new LinkedHashMap<>();
                for (String table : BACKUP_TABLES) {
                    if (!tabellaEsiste(table)) {
                        ((Map<String, Object>) manifest.get("tabelle")).put(table, Map.of("file", "", "righe", 0));
                        integritaTabelle.put(table, Map.of("stato", "TABELLA_ASSENTE_NEL_CATALOGO", "righe", 0, "sha256", sha256("[]")));
                        continue;
                    }
                    boolean fileTable = Set.of("importazioni_documentali", "admin_documenti_allegati",
                        "iva_prove_pagamento_documento").contains(table);
                    List<Map<String, Object>> rows = fileTable ? jdbc.queryForList("SELECT * FROM " + q(table))
                        : "admin_documenti".equals(table) ? righeTabelle.getOrDefault(table, List.of()) : null;
                    MessageDigest tableDigest = MessageDigest.getInstance("SHA-256");
                    String tableFile = "tables/" + table + ".json";
                    zip.putNextEntry(new ZipEntry(tableFile));
                    DigestOutputStream tableOut = new DigestOutputStream(new NonClosingOutputStream(zip), tableDigest);
                    long rowCount;
                    if (rows != null) {
                        mapper.writeValue(tableOut, rows);
                        rowCount = rows.size();
                    } else {
                        JsonGenerator tableGenerator = mapper.getFactory().createGenerator(tableOut);
                        tableGenerator.setCodec(mapper);
                        tableGenerator.writeStartArray();
                        java.util.concurrent.atomic.AtomicLong streamedRows = new java.util.concurrent.atomic.AtomicLong();
                        try (java.util.stream.Stream<Map<String,Object>> rowStream =
                                jdbc.queryForStream("SELECT * FROM " + q(table), new ColumnMapRowMapper())) {
                            rowStream.forEach(row -> {
                                try {
                                    long count = streamedRows.incrementAndGet();
                                    tableGenerator.writeObject(row);
                                    if (count % 500 == 0) tableGenerator.flush();
                                } catch (IOException ex) { throw new java.io.UncheckedIOException(ex); }
                            });
                        }
                        tableGenerator.writeEndArray();
                        tableGenerator.flush();
                        rowCount = streamedRows.get();
                    }
                    tableOut.flush();
                    zip.closeEntry();
                    zip.flush();
                    String tableHash = HexFormat.of().formatHex(tableDigest.digest());
                    ((Map<String, Object>) manifest.get("tabelle")).put(table,
                        Map.of("file", tableFile, "righe", rowCount, "sha256", tableHash));
                    integritaTabelle.put(table, Map.of("stato", "INCLUSO", "righe", rowCount, "sha256", tableHash));
                    if (!fileTable) continue;
                    for (Map<String, Object> row : rows) {
                        String path = valorePath(row);
                        String id = Objects.toString(row.get("id"), "sconosciuto");
                        String statoRiga = Objects.toString(row.get("stato"), "NON_APPLICABILE");
                        boolean equivalenteDb = contenutoDbEquivalente(table, row, righeTabelle);
                        Object expectedValue = row.containsKey("sha256_prova") ? row.get("sha256_prova") : row.get("sha256");
                        String expected = expectedValue == null ? "" : expectedValue.toString().trim();
                        boolean hashValido = expected.matches("(?i)[0-9a-f]{64}");
                        boolean equivalenteHash = hashValido && !"IGNORATA".equalsIgnoreCase(statoRiga)
                            && verifiedStorageHashes.contains(expected.toLowerCase(Locale.ROOT));
                        if (path == null) {
                            String stato = equivalenteDb ? "ECCEZIONE_DB_VERIFICATO" : equivalenteHash ? "ECCEZIONE_HASH_EQUIVALENTE_VERIFICATO" : "PERCORSO_ASSENTE_BLOCCANTE";
                            Map<String,Object> item = new LinkedHashMap<>();
                            item.put("table", table); item.put("id", id); item.put("tipo", table);
                            item.put("statoDocumentoCoda", statoRiga); item.put("stato", stato);
                            item.put("categoria", equivalenteDb ? "ASSENTE_STORICO_CON_EQUIVALENTE_DB"
                                : equivalenteHash ? "ASSENTE_CON_EQUIVALENTE_HASH_VERIFICATO" : "ASSENTE_UNICO_NON_RECUPERABILE");
                            item.put("motivazione", equivalenteDb
                                ? "Snapshot XML completo incluso e fingerprintato nel backup."
                                : equivalenteHash ? "Hash atteso corrispondente a un originale già incluso e verificato nel backup."
                                : "Riferimento storage assente senza equivalente verificato.");
                            if (equivalenteDb) item.put("snapshotSha256", fingerprintSnapshotDb(row, righeTabelle));
                            if (equivalenteHash) item.put("sha256Equivalente", expected.toLowerCase(Locale.ROOT));
                            fileManifest.add(item);
                            continue;
                        }
                        String pathHash = sha256(path);
                        String fileEntry = "files/" + table + "/" + id;
                        boolean zipEntryOpen = false;
                        try (InputStream input = storage.apriStream(path)) {
                            zip.putNextEntry(new ZipEntry(fileEntry));
                            zipEntryOpen = true;
                            StreamCopy copied = copiaEHash(input, zip);
                            zip.closeEntry();
                            zipEntryOpen = false;
                            zip.flush();
                            boolean reliable = expected.matches("(?i)[0-9a-f]{64}");
                            boolean matches = reliable && expected.equalsIgnoreCase(copied.sha256());
                            if (matches && !"iva_prove_pagamento_documento".equals(table))
                                verifiedStorageHashes.add(copied.sha256().toLowerCase(Locale.ROOT));
                            boolean equivalentHash = reliable && !"IGNORATA".equalsIgnoreCase(statoRiga)
                    && verifiedStorageHashes.contains(expected.toLowerCase(Locale.ROOT));
                            if (!matches && !equivalentHash) {
                                fileManifest.add(Map.of("table", table, "id", id, "tipo", table,
                                    "statoDocumentoCoda", statoRiga, "pathSha256", pathHash,
                                    "sha256Atteso", expected.isBlank() ? "ASSENTE" : expected,
                                    "sha256Letto", copied.sha256(),
                                    "stato", reliable ? "HASH_DISCORDANTE_BLOCCANTE" : "HASH_ATTESO_NON_AFFIDABILE_BLOCCANTE",
                                    "categoria", reliable ? "HASH_DISCORDANTE_UNICO" : "HASH_ATTESO_NON_AFFIDABILE",
                                    "motivazione", "Originale letto ma hash non verificato e nessun equivalente verificato."));
                                continue;
                            }
                            String state = matches ? "INCLUSO" : "ECCEZIONE_HASH_EQUIVALENTE_VERIFICATO";
                            Map<String,Object> item = new LinkedHashMap<>();
                            item.put("table", table); item.put("id", id); item.put("tipo", table);
                            item.put("statoDocumentoCoda", statoRiga); item.put("pathSha256", pathHash);
                            item.put("file", fileEntry); item.put("sha256", copied.sha256());
                            item.put("bytes", copied.bytes()); item.put("stato", state);
                            item.put("categoria", matches ? "PRESENTE_VERIFICATO" : "HASH_EQUIVALENTE_VERIFICATO");
                            item.put("motivazione", matches ? "Originale letto a chunk e SHA-256 coincidente."
                                : "Originale equivalente con SHA-256 già verificato e incluso nel backup.");
                            if (!matches) {
                                item.put("sha256Atteso", expected.isBlank() ? "ASSENTE" : expected);
                                item.put("sha256Equivalente", expected.toLowerCase(Locale.ROOT));
                            }
                            fileManifest.add(item);
                        } catch (Exception ex) {
                            if (zipEntryOpen) {
                                zip.closeEntry();
                                zip.flush();
                            }
                            if (equivalenteDb) {
                                Map<String,Object> item = new LinkedHashMap<>();
                                item.put("table", table); item.put("id", id); item.put("tipo", table);
                                item.put("statoDocumentoCoda", statoRiga); item.put("pathSha256", pathHash);
                                item.put("stato", "ECCEZIONE_DB_VERIFICATO");
                                item.put("categoria", "NON_LEGGIBILE_CON_SNAPSHOT_XML_COMPLETO");
                                item.put("motivazione", "Originale non leggibile; snapshot XML completo incluso e fingerprintato nel backup.");
                                item.put("snapshotSha256", fingerprintSnapshotDb(row, righeTabelle));
                                fileManifest.add(item);
                            } else {
                                fileManifest.add(Map.of("table", table, "id", id, "tipo", table,
                                    "statoDocumentoCoda", statoRiga, "pathSha256", pathHash,
                                    "stato", "NON_LEGGIBILE_BLOCCANTE", "categoria", "NON_LEGGIBILE_STORAGE",
                                    "fase", "LETTURA_ORIGINALE", "codice", dettaglioErroreStorage(ex),
                                    "motivazione", "Originale non leggibile dallo storage."));
                            }
                        }
                    }
                }
                manifest.put("integritaTabelle", integritaTabelle);
                manifest.put("hashOriginali", hashOriginaliManifest(fileManifest));
                manifest.put("hashSnapshot", hashSnapshotManifest(fileManifest));
                manifest.put("allegati", fileManifest.stream().limit(500).toList());
                manifest.put("allegatiDettagliOmissi", Math.max(0, fileManifest.size() - 500));
                boolean fileCompleti = fileManifest.stream().allMatch(x ->
                    Set.of("INCLUSO", "ECCEZIONE_DB_VERIFICATO", "ECCEZIONE_HASH_CON_DB_VERIFICATO",
                        "ECCEZIONE_HASH_EQUIVALENTE_VERIFICATO").contains(x.get("stato")));
                Map<String,Object> diagnostic = riepilogoDiagnostica(fileManifest);
                manifest.put("diagnosticaFile", diagnostic);
                manifest.put("eccezioniPerCategoriaStatoTabella", diagnostic.get("eccezioniPerCategoriaStatoTabella"));
                manifest.put("bloccantiPerCategoriaStatoTabella", diagnostic.get("bloccantiPerCategoriaStatoTabella"));
                boolean tabelleComplete = RESET_TABLES.stream().allMatch(t ->
                    tabellaEsiste(t) && integritaTabelle.containsKey(t)
                        && "INCLUSO".equals(((Map<?, ?>) integritaTabelle.get(t)).get("stato")));
                backupCompletoCalcolato = fileCompleti && tabelleComplete;
                manifest.put("backupCompleto", backupCompletoCalcolato);
                zip.putNextEntry(new ZipEntry("backup.json"));
                mapper.writerWithDefaultPrettyPrinter().writeValue(new NonClosingOutputStream(zip), manifest);
                zip.closeEntry();
                zip.flush();
                Map<String, Object> sums = new LinkedHashMap<>();
                sums.put("versioneFormato", 2);
                sums.put("fingerprintDati", fingerprintPrima);
                sums.put("conteggi", counts);
                sums.put("integritaTabelle", integritaTabelle);
                sums.put("backupCompleto", backupCompletoCalcolato);
                sums.put("tabelleIncluse", integritaTabelle.size());
                sums.put("tabelleAmbito", RESET_TABLES.size());
                sums.put("fileInclusi", fileManifest.stream().filter(x -> Set.of("INCLUSO","ECCEZIONE_HASH_CON_DB_VERIFICATO",
                    "ECCEZIONE_DB_VERIFICATO","ECCEZIONE_HASH_EQUIVALENTE_VERIFICATO").contains(x.get("stato"))).count());
                sums.put("fileBloccanti", fileManifest.stream().filter(x -> !Set.of("INCLUSO","ECCEZIONE_HASH_CON_DB_VERIFICATO",
                    "ECCEZIONE_DB_VERIFICATO","ECCEZIONE_HASH_EQUIVALENTE_VERIFICATO").contains(x.get("stato"))).count());
                sums.put("diagnosticaFile", diagnostic);
                sums.put("hashOriginali", hashOriginaliManifest(fileManifest));
                sums.put("hashSnapshot", hashSnapshotManifest(fileManifest));
                zip.putNextEntry(new ZipEntry("manifest.json"));
                mapper.writerWithDefaultPrettyPrinter().writeValue(new NonClosingOutputStream(zip), sums);
                zip.closeEntry();
                zip.flush();
                String fingerprintDopo = sha256(conteggi().toString() + "|" + hashDati());
                if (!fingerprintPrima.equals(fingerprintDopo))
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "BACKUP_DATI_VARIATI: i dati sono cambiati durante la generazione; ripetere anteprima e download.");
                if (backupCompletoCalcolato && proofStream) {
                    finalProofToken = creaBackupProofToken(fingerprintPrima);
                    byte[] marker = ("VECTO-BACKUP-COMPLETE|" + finalProofToken + "\n").getBytes(StandardCharsets.UTF_8);
                    CRC32 crc = new CRC32(); crc.update(marker);
                    ZipEntry complete = new ZipEntry("complete.marker");
                    complete.setMethod(ZipEntry.STORED); complete.setSize(marker.length);
                    complete.setCompressedSize(marker.length); complete.setCrc(crc.getValue());
                    zip.putNextEntry(complete); zip.write(marker); zip.closeEntry();
                }
                zip.finish();
                if (!backupCompletoCalcolato)
                    log.warn("VECTO_BACKUP_INCOMPLETE actor={} diagnostica={}", attore(), diagnostic);
                return new BackupGeneration(backupCompletoCalcolato, fingerprintPrima, diagnostic, finalProofToken);
            }
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("VECTO_BACKUP_STREAM_FAILED actor={} phase={} counts={} code={}",
                attore(), "GENERAZIONE_ZIP", counts, ex.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                "BACKUP_STREAM_FAILED: fase=GENERAZIONE_ZIP; conteggi=" + counts
                    + "; codice=" + ex.getClass().getSimpleName() + ".", ex);
        }
    }

    private StreamCopy copiaEHash(InputStream input, OutputStream output) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[8192];
        long total = 0;
        long pendingFlush = 0;
        int read;
        while ((read = input.read(buffer)) != -1) {
            output.write(buffer, 0, read);
            digest.update(buffer, 0, read);
            total += read;
            pendingFlush += read;
            if (pendingFlush >= 256 * 1024) {
                output.flush();
                pendingFlush = 0;
            }
        }
        return new StreamCopy(HexFormat.of().formatHex(digest.digest()), total);
    }

    private static final class NonClosingOutputStream extends FilterOutputStream {
        NonClosingOutputStream(OutputStream output) { super(output); }
        @Override public void close() throws IOException { flush(); }
    }

    private String fingerprintSnapshotDb(Map<String,Object> row, Map<String,List<Map<String,Object>>> rows) {
        Object documentoId = row.get("documento_id");
        if (documentoId == null) return "";
        for (Map<String,Object> documento : rows.getOrDefault("admin_documenti", List.of())) {
            if (!Objects.equals(Objects.toString(documento.get("id"), null), Objects.toString(documentoId, null))) continue;
            try {
                JsonNode root = mapper.readTree(Objects.toString(documento.get("dati_estratti"), ""));
                JsonNode xml = root.path("xmlCompleto");
                return xml.isObject() && xml.size() > 0 ? sha256(mapper.writeValueAsString(xml)) : "";
            } catch (Exception ignored) { return ""; }
        }
        return "";
    }

    public Map<String, Object> esegui(String conferma, String previewToken, String backupProof) {
        if (!CONFERMA.equals(conferma))
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Inserire esattamente: " + CONFERMA);
        Map<String, Long> counts = conteggi();
        verificaToken(previewToken, counts);
        String dataFingerprint = sha256(counts.toString() + "|" + hashDati());
        BackupProof proofRecord = backupProof == null ? null : backupProofs.get(chiaveBackup(backupProof));
        if (backupProof == null || backupProof.isBlank() || proofRecord == null
                || proofRecord.expiresAt() < Instant.now().getEpochSecond()
                || !proofRecord.fingerprint().equals(dataFingerprint) || !proofRecord.username().equals(attore()))
            throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED,
                "Scaricare il backup con questa anteprima e inviare la prova firmata del backup prima del reset.");
        List<String> blockers = blocchiContabili();
        if (!blockers.isEmpty())
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Reset bloccato da collegamenti contabili: " + blockers);
        boolean datiResetPresenti = RESET_TABLES.stream().anyMatch(table -> counts.getOrDefault(table, 0L) > 0);
        if (!datiResetPresenti) {
            backupProofs.remove(chiaveBackup(backupProof));
            Map<String, Long> preservati = new LinkedHashMap<>();
            for (String table : PRESERVED_TABLES)
                preservati.put(table, counts.getOrDefault(table, 0L));
            boolean tutteZero = RESET_TABLES.stream().allMatch(table -> counts.getOrDefault(table, 0L) == 0L);
            log.info("VECTO_DOCUMENT_RESET_NOOP actor={} counts=0 preserved={}", attore(), preservati);
            Map<String, Object> noOp = new LinkedHashMap<>();
            noOp.put("esito", "NO_OP");
            noOp.put("conteggi", counts);
            noOp.put("tabelleAmbitoZero", tutteZero);
            noOp.put("preservati", preservati);
            noOp.put("preservatiSha256", hashPreservati());
            noOp.put("storageEliminati", 0);
            noOp.put("storageOrfani", List.of());
            return noOp;
        }

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_SERIALIZABLE);
        List<String> storagePaths = tx.execute(status -> {
            Map<String, Long> lockedCounts = conteggi();
            if (!counts.equals(lockedCounts) || !dataFingerprint.equals(sha256(lockedCounts.toString() + "|" + hashDati())))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Dati o conteggi sono cambiati durante la conferma: eseguire una nuova anteprima e backup.");
            List<String> lockedBlockers = blocchiContabili();
            if (!lockedBlockers.isEmpty())
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Reset bloccato da collegamenti contabili: " + lockedBlockers);
            String preservedBefore = hashPreservati();
            List<String> paths = raccogliPercorsiStorage();
            String recoveryToken = tokenStorage(paths);
            log.info("VECTO_DOCUMENT_RESET_STORAGE_PENDING actor={} operationId={} objectCount={} pathsFingerprint={} retryToken={}",
                attore(), UUID.randomUUID(), paths.size(), sha256(paths.stream().sorted().toList().toString()), recoveryToken);
            for (String table : RESET_TABLES) {
                if (tabellaEsiste(table)) jdbc.update("DELETE FROM " + q(table));
            }
            Map<String, Long> after = conteggi();
            for (String table : RESET_TABLES) {
                if (after.getOrDefault(table, 0L) != 0L)
                    throw new IllegalStateException("Reset incompleto: " + table + "=" + after.get(table));
            }
            for (String preserved : PRESERVED_TABLES) {
                if (!Objects.equals(counts.getOrDefault(preserved, 0L), after.getOrDefault(preserved, 0L)))
                    throw new IllegalStateException("Il reset ha modificato una tabella preservata: " + preserved);
            }
            if (!preservedBefore.equals(hashPreservati()))
                throw new IllegalStateException("Il reset ha modificato il contenuto di una tabella preservata.");
            return paths;
        });
        backupProofs.remove(chiaveBackup(backupProof));

        List<String> orfani = new ArrayList<>();
        int eliminati = 0;
        for (String path : storagePaths) {
            try {
                storage.eliminaStrict(path);
                eliminati++;
            } catch (Exception ex) {
                orfani.add(path);
            }
        }
        log.info("VECTO_DOCUMENT_RESET_COMPLETED actor={} counts={} storageDeleted={} storageOrphans={}",
            attore(), counts, eliminati, orfani.size());
        Map<String, Long> conteggiEliminati = new LinkedHashMap<>();
        for (String table : RESET_TABLES) conteggiEliminati.put(table, counts.getOrDefault(table, 0L));
        counts.forEach((key, value) -> {
            if (key.startsWith("admin_documenti_") || key.startsWith("importazioni_documentali_stato_"))
                conteggiEliminati.put(key, value);
        });
        Map<String, Object> esito = new LinkedHashMap<>();
        esito.put("esito", orfani.isEmpty() ? "COMPLETATO" : "COMPLETATO_CON_ORFANI");
        esito.put("conteggiPrima", counts);
        esito.put("conteggiEliminati", conteggiEliminati);
        esito.put("storageEliminati", eliminati);
        esito.put("storageOrfani", orfani);
        esito.put("retryStorageToken", orfani.isEmpty() ? "" : tokenStorage(orfani));
        esito.put("audit", "VECTO_DOCUMENT_RESET_COMPLETED");
        return esito;
    }

    public Map<String, Object> retryStorage(List<String> paths, String retryToken) {
        if (retryToken == null || retryToken.isBlank())
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Token di retry obbligatorio.");
        List<String> percorsiFirmati = decodificaTokenStorage(retryToken);
        List<String> richiesti = paths == null ? List.of() : paths.stream().distinct().sorted().toList();
        if (!richiesti.isEmpty() && !richiesti.equals(percorsiFirmati))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "I percorsi non corrispondono al token di retry.");
        if (percorsiFirmati.isEmpty() || percorsiFirmati.size() > 500)
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Il token non contiene percorsi da riprovare.");
        for (String path : percorsiFirmati) {
            boolean validoLegacy = path != null && path.matches("amministrazione/[0-9a-fA-F-]{36}/[A-Za-z0-9._ -]{1,180}");
            boolean validoR2 = path != null && path.matches("r2:amministrazione/[0-9a-fA-F-]{36}/[A-Za-z0-9._ -]{1,180}");
            if (!validoLegacy && !validoR2)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Percorso storage fuori dall'area documentale.");
            if (percorsoAncoraReferenziato(path))
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Retry bloccato: l'oggetto storage risulta ancora referenziato da una riga documentale/importazione.");
        }
        List<String> eliminati = new ArrayList<>();
        List<String> orfani = new ArrayList<>();
        for (String path : percorsiFirmati) {
            try { storage.eliminaStrict(path); eliminati.add(path); }
            catch (Exception e) { orfani.add(path); }
        }
        return Map.of("storageEliminati", eliminati, "storageOrfani", orfani,
            "retryStorageToken", orfani.isEmpty() ? "" : tokenStorage(orfani));
    }

    private boolean percorsoAncoraReferenziato(String path) {
        for (String[] source : List.of(
                new String[]{"admin_documenti_allegati", "percorso_storage"},
                new String[]{"importazioni_documentali", "percorso_storage"},
                new String[]{"iva_prove_pagamento_documento", "percorso_prova"})) {
            String table = source[0], column = source[1];
            if (tabellaEsiste(table)) {
                Long count = jdbc.queryForObject("SELECT COUNT(*) FROM " + q(table) + " WHERE " + column + " = ?",
                    Long.class, path);
                if (count != null && count > 0) return true;
            }
        }
        return false;
    }

    private String tokenStorage(List<String> paths) {
        try {
            Map<String, Object> payload = Map.of(
                "expiresAt", Instant.now().plusSeconds(86400).getEpochSecond(),
                "paths", paths.stream().distinct().sorted().toList());
            byte[] iv = new byte[12];
            new SecureRandom().nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(chiaveStorage(), "AES"), new GCMParameterSpec(128, iv));
            byte[] encrypted = cipher.doFinal(mapper.writeValueAsBytes(payload));
            byte[] token = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, token, 0, iv.length);
            System.arraycopy(encrypted, 0, token, iv.length, encrypted.length);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(token);
        } catch (Exception e) {
            throw new IllegalStateException("Impossibile generare il token cifrato di retry storage", e);
        }
    }

    private List<String> decodificaTokenStorage(String token) {
        try {
            byte[] raw = Base64.getUrlDecoder().decode(token);
            if (raw.length < 29) throw new IllegalArgumentException("Token troppo corto");
            byte[] iv = Arrays.copyOfRange(raw, 0, 12);
            byte[] encrypted = Arrays.copyOfRange(raw, 12, raw.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(chiaveStorage(), "AES"), new GCMParameterSpec(128, iv));
            JsonNode payload = mapper.readTree(cipher.doFinal(encrypted));
            if (Instant.now().getEpochSecond() > payload.path("expiresAt").asLong(0))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Token retry scaduto.");
            List<String> paths = mapper.convertValue(payload.path("paths"),
                new com.fasterxml.jackson.core.type.TypeReference<List<String>>() {});
            return paths == null ? List.of() : paths;
        } catch (ResponseStatusException e) { throw e; }
        catch (Exception e) { throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Token cifrato di retry non valido."); }
    }

    private byte[] chiaveStorage() throws Exception {
        return java.security.MessageDigest.getInstance("SHA-256").digest(jwtSecret.getBytes(StandardCharsets.UTF_8));
    }

    private Map<String, Long> conteggi() {
        Map<String, Long> result = new LinkedHashMap<>();
        LinkedHashSet<String> tablesToCount = new LinkedHashSet<>(RESET_TABLES);
        tablesToCount.addAll(BLOCKER_TABLES);
        tablesToCount.addAll(PRESERVED_TABLES);
        for (String table : tablesToCount) {
            result.put(table, tabellaEsiste(table) ? jdbc.queryForObject("SELECT COUNT(*) FROM " + q(table), Long.class) : 0L);
        }
        for (String stato : List.of("BOZZA", "REGISTRATO", "ARCHIVIATO")) {
            result.put("admin_documenti_stato_" + stato,
                tabellaEsiste("admin_documenti") ? contaStato("admin_documenti", "stato", stato) : 0L);
        }
        for (String stato : List.of("DA_REVISIONARE", "REGISTRATA", "IGNORATA", "ERRORE", "ARCHIVIATA")) {
            result.put("importazioni_documentali_stato_" + stato,
                tabellaEsiste("importazioni_documentali") ? contaStato("importazioni_documentali", "stato", stato) : 0L);
        }
        if (tabellaEsiste("admin_documenti")) {
            result.put("admin_documenti_con_data_scadenza",
                jdbc.queryForObject("SELECT COUNT(*) FROM " + q("admin_documenti") + " WHERE data_scadenza IS NOT NULL", Long.class));
        }
        result.put("admin_documenti_attivi", result.getOrDefault("admin_documenti_stato_BOZZA", 0L)
            + result.getOrDefault("admin_documenti_stato_REGISTRATO", 0L));
        result.put("admin_documenti_archiviati", result.getOrDefault("admin_documenti_stato_ARCHIVIATO", 0L));
        return result;
    }

    private long contaStato(String table, String column, String stato) {
        if (!table.matches("[a-z0-9_]+") || !column.matches("[a-z_]+")) throw new IllegalArgumentException("Identificatore non valido");
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + q(table) + " WHERE " + column + " = ?", Long.class, stato);
    }

    private List<String> blocchiContabili() {
        List<String> result = new ArrayList<>();
        // Scopre anche FK non previste dal modello applicativo: ogni dipendenza sconosciuta blocca,
        // invece di lasciare che una DELETE fallisca o cancelli dati estranei.
        Set<String> gestite = new HashSet<>(RESET_TABLES);
        for (String parent : RESET_TABLES) {
            for (String dipendenza : dipendenzeEsterne(parent)) {
                String tabellaFiglia = dipendenza.substring(0, dipendenza.indexOf('.'));
                if (gestite.contains(tabellaFiglia)) continue;
                result.add("FK_NON_GESTITA:" + dipendenza);
            }
        }
        // Configurazioni, regole, veicoli, utenti e anagrafiche restano fuori ambito.
        return result.stream().distinct().toList();
    }

    private List<String> dipendenzeEsterne(String parent) {
        List<String> result = new ArrayList<>();
        try (Connection c = dataSource.getConnection()) {
            DatabaseMetaData md = c.getMetaData();
            String upper = parent.toUpperCase(Locale.ROOT);
            String[] catalogs = new String[]{c.getCatalog()};
            String[] schemas = isMySqlCompatible(md)
                ? new String[]{null}
                : new String[]{SCHEMA, SCHEMA.toUpperCase(Locale.ROOT)};
            for (String catalog : catalogs) {
                for (String schema : schemas) {
                    for (String parentName : new String[]{parent, upper}) {
                        try (ResultSet rs = md.getExportedKeys(catalog, schema, parentName)) {
                            while (rs.next()) {
                                String child = rs.getString("FKTABLE_NAME");
                                String fkColumn = rs.getString("FKCOLUMN_NAME");
                                String pkColumn = rs.getString("PKCOLUMN_NAME");
                                if (child != null) child = child.toLowerCase(Locale.ROOT);
                                if (fkColumn != null) fkColumn = fkColumn.toLowerCase(Locale.ROOT);
                                if (pkColumn != null) pkColumn = pkColumn.toLowerCase(Locale.ROOT);
                                if (child == null || fkColumn == null || pkColumn == null
                                        || !child.matches("[a-z0-9_]+") || !fkColumn.matches("[a-z0-9_]+")
                                        || !pkColumn.matches("[a-z0-9_]+")) continue;
                                String relation = child + "." + fkColumn;
                                if (result.contains(relation)) continue;
                                long count = jdbc.queryForObject("SELECT COUNT(*) FROM " + q(child)
                                    + " c JOIN " + q(parent) + " p ON c." + fkColumn + "=p." + pkColumn, Long.class);
                                if (count > 0) result.add(relation + "=" + count);
                            }
                        }
                    }
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Impossibile inventariare le FK verso " + parent, e);
        }
        result.addAll(dipendenzePerColonna(parent, result));
        return result;
    }

    /**
     * Fallback prudenziale per relazioni applicative modellate come Long anziché
     * @ManyToOne/FK fisica (es. importazioni_documentali.documento_id e scadenze generate).
     */
    private List<String> dipendenzePerColonna(String parent, List<String> giaTrovate) {
        List<String> result = new ArrayList<>();
        Set<String> colonneRiferimento = switch (parent) {
            case "admin_documenti" -> Set.of("documento_id", "document_id", "id_documento");
            case "iva_registrazioni" -> Set.of("registrazione_id", "iva_registrazione_id");
            default -> Set.of();
        };
        if (colonneRiferimento.isEmpty()) return result;
        try (Connection c = dataSource.getConnection()) {
            DatabaseMetaData md = c.getMetaData();
            Set<String> tabelle = new LinkedHashSet<>();
            String[] catalogs = new String[]{c.getCatalog()};
            String[] schemas = isMySqlCompatible(md)
                ? new String[]{null}
                : new String[]{SCHEMA, SCHEMA.toUpperCase(Locale.ROOT)};
            for (String catalog : catalogs) {
                for (String schema : schemas) {
                    try (ResultSet rs = md.getTables(catalog, schema, "%", new String[]{"TABLE"})) {
                        while (rs.next()) {
                            String tableSchema = rs.getString("TABLE_SCHEM");
                            String tableCatalog = rs.getString("TABLE_CAT");
                            boolean inDatabase = isMySqlCompatible(md)
                                ? catalog.equalsIgnoreCase(String.valueOf(tableCatalog))
                                : SCHEMA.equalsIgnoreCase(String.valueOf(tableSchema))
                                    || SCHEMA.equalsIgnoreCase(String.valueOf(tableCatalog));
                            if (!inDatabase) continue;
                            String table = rs.getString("TABLE_NAME");
                            if (table != null) tabelle.add(table.toLowerCase(Locale.ROOT));
                        }
                    }
                }
            }
            for (String child : tabelle) {
                if (child.equals(parent) || !child.matches("[a-z0-9_]+")) continue;
                try (Statement statement = c.createStatement();
                     ResultSet columns = statement.executeQuery("SELECT * FROM " + q(child) + " WHERE 1=0")) {
                    ResultSetMetaData metadata = columns.getMetaData();
                    for (int i = 1; i <= metadata.getColumnCount(); i++) {
                        String column = metadata.getColumnName(i).toLowerCase(Locale.ROOT);
                        if (!colonneRiferimento.contains(column)) continue;
                        String relation = child + "." + column;
                        if (giaTrovate.stream().anyMatch(x -> x.startsWith(relation + "="))) continue;
                        long count = jdbc.queryForObject("SELECT COUNT(*) FROM " + q(child)
                            + " c JOIN " + q(parent) + " p ON c." + column + "=p.id", Long.class);
                        if (count > 0) result.add(relation + "=" + count);
                    }
                } catch (SQLException | org.springframework.dao.DataAccessException ignored) {
                    // Tabelle non interrogabili non sono inferite: le FK fisiche restano coperte dal metadata.
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Impossibile enumerare le tabelle per " + parent, e);
        }
        return result;
    }

    private List<String> raccogliPercorsiStorage() {
        List<String> result = new ArrayList<>();
        for (String[] source : List.of(
                new String[]{"admin_documenti_allegati", "percorso_storage"},
                new String[]{"importazioni_documentali", "percorso_storage"},
                new String[]{"iva_prove_pagamento_documento", "percorso_prova"})) {
            String table = source[0], column = source[1];
            if (!tabellaEsiste(table)) continue;
            for (Map<String, Object> row : jdbc.queryForList("SELECT " + column + " FROM " + q(table) + " WHERE " + column + " IS NOT NULL")) {
                Object value = row.get(column);
                if (value != null && !value.toString().isBlank()) result.add(value.toString());
            }
        }
        return result.stream().distinct().toList();
    }

    public Map<String,Object> diagnosticaStorage() {
        Map<String,List<Map<String,Object>>> rows = new LinkedHashMap<>();
        for (String table : List.of("admin_documenti", "admin_documenti_allegati",
                "importazioni_documentali", "iva_prove_pagamento_documento")) {
            rows.put(table, tabellaEsiste(table) ? jdbc.queryForList("SELECT * FROM " + q(table)) : List.of());
        }
        List<Map<String,Object>> items = new ArrayList<>();
        Set<String> verifiedStorageHashes = new HashSet<>();
        for (String table : List.of("admin_documenti_allegati", "importazioni_documentali",
                "iva_prove_pagamento_documento")) {
            for (Map<String,Object> row : rows.getOrDefault(table, List.of())) {
                String path = valorePath(row);
                String id = Objects.toString(row.get("id"), "sconosciuto");
                String state = Objects.toString(row.get("stato"), "NON_APPLICABILE");
                boolean equivalentDb = contenutoDbEquivalente(table, row, rows);
                Object expectedValue = row.containsKey("sha256_prova") ? row.get("sha256_prova") : row.get("sha256");
                String expected = expectedValue == null ? "" : expectedValue.toString().trim();
                boolean reliable = expected.matches("(?i)[0-9a-f]{64}");
                boolean equivalentHash = reliable && !"IGNORATA".equalsIgnoreCase(state)
                    && verifiedStorageHashes.contains(expected.toLowerCase(Locale.ROOT));
                if (path == null) {
                    Map<String,Object> item = new LinkedHashMap<>();
                    item.put("table", table); item.put("tipo", table); item.put("id", id);
                    item.put("statoDocumentoCoda", state);
                    item.put("stato", equivalentDb ? "ECCEZIONE_DB_VERIFICATO"
                        : equivalentHash ? "ECCEZIONE_HASH_EQUIVALENTE_VERIFICATO" : "PERCORSO_ASSENTE_BLOCCANTE");
                    item.put("categoria", equivalentDb ? "ASSENTE_STORICO_CON_EQUIVALENTE_DB"
                        : equivalentHash ? "ASSENTE_CON_EQUIVALENTE_HASH_VERIFICATO" : "ASSENTE_UNICO_NON_RECUPERABILE");
                    item.put("motivazione", equivalentDb ? "Snapshot XML completo incluso e fingerprintato nel backup."
                        : equivalentHash ? "Hash atteso corrispondente a un originale incluso e verificato."
                        : "Percorso storage assente senza equivalente verificato.");
                    if (equivalentDb) item.put("snapshotSha256", fingerprintSnapshotDb(row, rows));
                    if (equivalentHash) item.put("sha256Equivalente", expected.toLowerCase(Locale.ROOT));
                    items.add(item);
                    continue;
                }
                Map<String,Object> item = new LinkedHashMap<>();
                item.put("table", table); item.put("tipo", table); item.put("id", id);
                item.put("statoDocumentoCoda", state); item.put("pathSha256", sha256(path));
                try (InputStream input = storage.apriStream(path)) {
                    StreamCopy copied = copiaEHash(input, OutputStream.nullOutputStream());
                    boolean matches = reliable && expected.equalsIgnoreCase(copied.sha256());
                    if (matches && !"iva_prove_pagamento_documento".equals(table))
                        verifiedStorageHashes.add(copied.sha256().toLowerCase(Locale.ROOT));
                    equivalentHash = reliable && verifiedStorageHashes.contains(expected.toLowerCase(Locale.ROOT));
                    if (matches) {
                        item.put("stato", "INCLUSO"); item.put("categoria", "PRESENTE_VERIFICATO");
                    } else if (equivalentHash) {
                        item.put("stato", "ECCEZIONE_HASH_EQUIVALENTE_VERIFICATO");
                        item.put("categoria", "HASH_EQUIVALENTE_VERIFICATO");
                        item.put("sha256Equivalente", expected.toLowerCase(Locale.ROOT));
                    } else {
                        item.put("stato", reliable ? "HASH_DISCORDANTE_BLOCCANTE" : "HASH_ATTESO_NON_AFFIDABILE_BLOCCANTE");
                        item.put("categoria", reliable ? "HASH_DISCORDANTE_UNICO" : "HASH_ATTESO_NON_AFFIDABILE");
                    }
                    item.put("sha256Atteso", expected.isBlank() ? "ASSENTE" : expected);
                    item.put("sha256Letto", copied.sha256());
                    item.put("bytes", copied.bytes());
                    item.put("motivazione", matches ? "Originale leggibile e SHA-256 coincidente."
                        : equivalentHash ? "Originale equivalente con SHA-256 già verificato e incluso."
                        : "Originale letto ma hash non verificabile e nessun equivalente SHA-256 verificato.");
                } catch (Exception ex) {
                    if (equivalentDb) {
                        item.put("stato", "ECCEZIONE_DB_VERIFICATO");
                        item.put("categoria", "NON_LEGGIBILE_CON_SNAPSHOT_XML_COMPLETO");
                        item.put("snapshotSha256", fingerprintSnapshotDb(row, rows));
                        item.put("motivazione", "Originale non leggibile; snapshot XML completo incluso e fingerprintato.");
                    } else {
                        item.put("stato", "NON_LEGGIBILE_BLOCCANTE");
                        item.put("categoria", "NON_LEGGIBILE_STORAGE");
                        item.put("fase", "LETTURA_ORIGINALE");
                        item.put("codice", dettaglioErroreStorage(ex));
                        item.put("motivazione", "Originale non leggibile dallo storage.");
                    }
                }
                items.add(item);
            }
        }
        Map<String,Object> summary = riepilogoDiagnostica(items);
        summary.put("riferimentiAnalizzati", items.size());
        return summary;
    }

    private String dettaglioErroreStorage(Exception ex) {
        String message = Objects.toString(ex.getMessage(), "");
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("(?i)HTTP\\s*(\\d{3})").matcher(message);
        return matcher.find() ? "HTTP_" + matcher.group(1) : ex.getClass().getSimpleName();
    }

    private boolean contenutoDbEquivalente(String table, Map<String,Object> row,
            Map<String,List<Map<String,Object>>> righeTabelle) {
        // Solo la coda XML può essere ricostruita dallo snapshot; allegati definitivi e prove
        // pagamento sono originali binari e non vengono mai sostituiti da dati_estratti.
        if (!"importazioni_documentali".equals(table)) return false;
        String nomeOriginale = Objects.toString(row.get("nome_originale"), "").toLowerCase(Locale.ROOT);
        if (!nomeOriginale.endsWith(".xml")) return false;
        String state = Objects.toString(row.get("stato"), "").trim().toUpperCase(Locale.ROOT);
        if (!Set.of("ERRORE", "ARCHIVIATA", "REGISTRATA", "DA_REVISIONARE", "IN_REVISIONE", "REVIEW", "IGNORATA").contains(state))
            return false;
        Object documentoId = row.get("documento_id");
        if (documentoId == null) return false;
        for (Map<String,Object> documento : righeTabelle.getOrDefault("admin_documenti", List.of())) {
            if (!Objects.equals(Objects.toString(documento.get("id"), null), Objects.toString(documentoId, null))) continue;
            Object dati = documento.get("dati_estratti");
            if (dati == null) return false;
            try {
                JsonNode root = mapper.readTree(dati.toString());
                JsonNode xml = root.path("xmlCompleto");
                if (!xml.isObject() || xml.size() == 0 || contieneBinarioNonArchiviato(xml)
                        || strutturaTroncata(root, 0) || snapshotSegnatoTroncato(root)) return false;
                return true;
            } catch (Exception ignored) { return false; }
        }
        return false;
    }

    private boolean snapshotSegnatoTroncato(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) return false;
        if (node.isObject()) {
            if (node.path("_truncated").asBoolean(false) || node.path("truncated").asBoolean(false)
                    || node.path("troncato").asBoolean(false) || node.path("completo").isBoolean() && !node.path("completo").asBoolean()
                    || node.path("complete").isBoolean() && !node.path("complete").asBoolean()) return true;
            var fields = node.fields();
            while (fields.hasNext()) if (snapshotSegnatoTroncato(fields.next().getValue())) return true;
        } else if (node.isArray()) {
            for (JsonNode child : node) if (snapshotSegnatoTroncato(child)) return true;
        }
        return false;
    }

    private boolean strutturaTroncata(JsonNode node, int profondita) {
        if (node == null || node.isMissingNode() || node.isNull()) return false;
        if (profondita > 12) return true;
        if (node.isObject()) {
            var fields = node.fields();
            while (fields.hasNext()) if (strutturaTroncata(fields.next().getValue(), profondita + 1)) return true;
        } else if (node.isArray()) {
            for (JsonNode child : node) if (strutturaTroncata(child, profondita + 1)) return true;
        }
        return false;
    }

    private boolean contieneBinarioNonArchiviato(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) return false;
        if (node.isObject()) {
            if (node.path("_contenutoBinarioNonArchiviato").asBoolean(false)) return true;
            var fields = node.fields();
            while (fields.hasNext()) if (contieneBinarioNonArchiviato(fields.next().getValue())) return true;
        } else if (node.isArray()) {
            for (JsonNode child : node) if (contieneBinarioNonArchiviato(child)) return true;
        }
        return false;
    }

    private List<Map<String,Object>> hashOriginaliManifest(List<Map<String,Object>> files) {
        return files.stream().filter(x -> x.get("sha256") != null && x.get("bytes") != null)
            .map(x -> {
                Map<String,Object> item = new LinkedHashMap<>();
                item.put("tabella", Objects.toString(x.get("table"), Objects.toString(x.get("tipo"), "SCONOSCIUTO")));
                item.put("sha256", x.get("sha256"));
                item.put("bytes", x.get("bytes"));
                item.put("stato", x.get("stato"));
                if (x.get("sha256Equivalente") != null) item.put("sha256Equivalente", x.get("sha256Equivalente"));
                return item;
            }).toList();
    }

    private List<Map<String,Object>> hashSnapshotManifest(List<Map<String,Object>> files) {
        Map<String,List<Map<String,Object>>> grouped = new TreeMap<>();
        for (Map<String,Object> item : files) {
            Object snapshotHash = item.get("snapshotSha256");
            if (snapshotHash == null || snapshotHash.toString().isBlank()) continue;
            String key = Objects.toString(item.get("table"), "") + "|" + snapshotHash + "|"
                + Objects.toString(item.get("statoDocumentoCoda"), "");
            grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(item);
        }
        List<Map<String,Object>> result = new ArrayList<>();
        for (List<Map<String,Object>> group : grouped.values()) {
            Map<String,Object> first = group.get(0);
            result.add(Map.of("tabella", Objects.toString(first.get("table"), ""),
                "statoDocumentoCoda", Objects.toString(first.get("statoDocumentoCoda"), ""),
                "snapshotSha256", Objects.toString(first.get("snapshotSha256"), ""),
                "conteggio", group.size()));
        }
        return result;
    }

    private List<Map<String,Object>> raggruppaPerCategoriaStatoTabella(List<Map<String,Object>> files, boolean soloEccezioni) {
        Map<String,List<Map<String,Object>>> grouped = new TreeMap<>();
        for (Map<String,Object> item : files) {
            String state = Objects.toString(item.get("stato"), "SCONOSCIUTO");
            boolean exception = state.startsWith("ECCEZIONE");
            boolean blocking = !Set.of("INCLUSO", "ECCEZIONE_DB_VERIFICATO",
                "ECCEZIONE_HASH_CON_DB_VERIFICATO", "ECCEZIONE_HASH_EQUIVALENTE_VERIFICATO").contains(state);
            if (soloEccezioni ? !exception : !blocking) continue;
            String table = Objects.toString(item.get("table"), Objects.toString(item.get("tipo"), "SCONOSCIUTO"));
            String category = Objects.toString(item.get("categoria"), "SCONOSCIUTA");
            String queueState = Objects.toString(item.get("statoDocumentoCoda"), "NON_APPLICABILE");
            grouped.computeIfAbsent(table + "|" + category + "|" + queueState + "|" + state, k -> new ArrayList<>()).add(item);
        }
        List<Map<String,Object>> result = new ArrayList<>();
        for (List<Map<String,Object>> group : grouped.values()) {
            Map<String,Object> first = group.get(0);
            Map<String,Object> entry = new LinkedHashMap<>();
            entry.put("tabella", Objects.toString(first.get("table"), Objects.toString(first.get("tipo"), "SCONOSCIUTO")));
            entry.put("categoria", Objects.toString(first.get("categoria"), "SCONOSCIUTA"));
            entry.put("statoDocumentoCoda", Objects.toString(first.get("statoDocumentoCoda"), "NON_APPLICABILE"));
            entry.put("statoFile", Objects.toString(first.get("stato"), "SCONOSCIUTO"));
            entry.put("conteggio", group.size());
            entry.put("idCampione", group.stream().map(x -> Objects.toString(x.get("id"), ""))
                .filter(x -> !x.isBlank()).distinct().limit(20).toList());
            entry.put("pathSha256Campione", group.stream().map(x -> Objects.toString(x.get("pathSha256"), ""))
                .filter(x -> !x.isBlank()).distinct().limit(20).toList());
            result.add(entry);
        }
        return result;
    }

    private Map<String,Object> riepilogoDiagnostica(List<Map<String,Object>> files) {
        Map<String,Object> totale = new LinkedHashMap<>();
        Map<String,Map<String,Long>> perTipo = new TreeMap<>();
        Map<String,Map<String,Long>> perStatoDocumentoCoda = new TreeMap<>();
        for (Map<String,Object> file : files) {
            String tipo = Objects.toString(file.get("tipo"), Objects.toString(file.get("table"), "SCONOSCIUTO"));
            String stato = Objects.toString(file.get("stato"), "SCONOSCIUTO");
            String statoCoda = Objects.toString(file.get("statoDocumentoCoda"), "NON_APPLICABILE");
            perTipo.computeIfAbsent(tipo, k -> new TreeMap<>()).merge(stato, 1L, Long::sum);
            perStatoDocumentoCoda.computeIfAbsent(statoCoda, k -> new TreeMap<>()).merge(stato, 1L, Long::sum);
        }
        long attesi = files.size();
        long presenti = files.stream().filter(x -> "INCLUSO".equals(x.get("stato"))).count();
        long eccezioni = files.stream().filter(x -> "ECCEZIONE_DB_VERIFICATO".equals(x.get("stato"))
            || "ECCEZIONE_HASH_CON_DB_VERIFICATO".equals(x.get("stato"))
            || "ECCEZIONE_HASH_EQUIVALENTE_VERIFICATO".equals(x.get("stato"))).count();
        long mancanti = files.stream().filter(x -> "PERCORSO_ASSENTE_BLOCCANTE".equals(x.get("stato"))).count();
        long discordanti = files.stream().filter(x -> "HASH_DISCORDANTE_BLOCCANTE".equals(x.get("stato"))
            || "ECCEZIONE_HASH_CON_DB_VERIFICATO".equals(x.get("stato"))).count();
        long nonLeggibili = files.stream().filter(x -> "NON_LEGGIBILE_BLOCCANTE".equals(x.get("stato"))).count();
        totale.put("attesi", attesi); totale.put("presentiVerificati", presenti);
        totale.put("eccezioniEsplicite", eccezioni); totale.put("mancanti", mancanti);
        totale.put("hashDiscordanti", discordanti); totale.put("nonLeggibili", nonLeggibili);
        totale.put("perTipo", perTipo);
        totale.put("perStatoDocumentoCoda", perStatoDocumentoCoda);
        totale.put("eccezioniPerCategoriaStatoTabella", raggruppaPerCategoriaStatoTabella(files, true));
        totale.put("bloccantiPerCategoriaStatoTabella", raggruppaPerCategoriaStatoTabella(files, false));
        totale.put("eccezioni", files.stream().filter(x -> x.get("stato") != null
            && Objects.toString(x.get("stato")).startsWith("ECCEZIONE")).limit(100).toList());
        totale.put("bloccanti", files.stream().filter(x -> !Set.of("INCLUSO","ECCEZIONE_DB_VERIFICATO",
            "ECCEZIONE_HASH_CON_DB_VERIFICATO","ECCEZIONE_HASH_EQUIVALENTE_VERIFICATO").contains(x.get("stato"))).limit(100).toList());
        return totale;
    }

    private String valorePath(Map<String, Object> row) {
        for (String key : List.of("percorso_storage", "percorsoStorage", "percorso_prova", "percorsoProva")) {
            Object value = row.get(key);
            if (value != null && !value.toString().isBlank()) return value.toString();
        }
        return null;
    }

    private String nomeFile(String table, Map<String, Object> row) {
        Object id = row.get("id");
        Object nome = row.get("nome_originale");
        String safe = nome == null ? table + "-" + id : nome.toString().replaceAll("[^A-Za-z0-9._-]", "_");
        return table + "/" + id + "-" + safe;
    }

    private boolean tabellaEsiste(String table) {
        if (table == null || !table.matches("[a-z0-9_]+"))
            throw new IllegalArgumentException("Identificatore SQL non valido");
        try (Connection c = dataSource.getConnection()) {
            DatabaseMetaData md = c.getMetaData();
            String upper = table.toUpperCase(Locale.ROOT);
            String[] catalogs = new String[]{c.getCatalog()};
            String[] schemas = isMySqlCompatible(md)
                ? new String[]{null}
                : new String[]{SCHEMA, SCHEMA.toUpperCase(Locale.ROOT)};
            for (String catalog : catalogs) {
                for (String schema : schemas) {
                    for (String name : new String[]{table, upper}) {
                        try (ResultSet rs = md.getTables(catalog, schema, name, new String[]{"TABLE"})) {
                            if (rs.next()) return true;
                        }
                    }
                }
            }
            return false;
        } catch (SQLException e) {
            throw new IllegalStateException("Impossibile verificare tabella " + table, e);
        }
    }

    private boolean colonnaEsiste(String table, String column) {
        if (!table.matches("[a-z0-9_]+") || !column.matches("[a-z0-9_]+"))
            throw new IllegalArgumentException("Identificatore SQL non valido");
        try (Connection c = dataSource.getConnection()) {
            DatabaseMetaData md = c.getMetaData();
            String catalog = c.getCatalog();
            String schema = isMySqlCompatible(md) ? null : SCHEMA;
            try (ResultSet rs = md.getColumns(catalog, schema, table, column)) {
                if (rs.next()) return true;
            }
            try (ResultSet rs = md.getColumns(catalog, schema, table.toUpperCase(Locale.ROOT), column.toUpperCase(Locale.ROOT))) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Impossibile verificare colonna " + table + "." + column, e);
        }
    }

    private String q(String table) {
        if (table == null || !table.matches("[a-z0-9_]+"))
            throw new IllegalArgumentException("Identificatore SQL non valido");
        try (Connection c = dataSource.getConnection()) {
            DatabaseMetaData md = c.getMetaData();
            String catalog = isMySqlCompatible(md) ? catalogoCorrente(c) : null;
            return qualificaTabellaPerDatabase(md.getDatabaseProductName(), catalog, table);
        } catch (SQLException e) {
            throw new IllegalStateException("Impossibile determinare il catalogo JDBC corrente", e);
        }
    }

    private boolean isMySqlCompatible(DatabaseMetaData metadata) throws SQLException {
        String product = metadata.getDatabaseProductName();
        return product != null && (product.toLowerCase(Locale.ROOT).contains("mysql")
            || product.toLowerCase(Locale.ROOT).contains("tidb"));
    }

    private String catalogoCorrente(Connection connection) throws SQLException {
        String catalog = connection.getCatalog();
        if (catalog == null || catalog.isBlank())
            throw new IllegalStateException("Il catalogo JDBC corrente non è configurato");
        return catalog;
    }

    private String catalogoManifest() {
        try (Connection c = dataSource.getConnection()) {
            DatabaseMetaData md = c.getMetaData();
            return isMySqlCompatible(md) ? catalogoCorrente(c) : SCHEMA;
        } catch (SQLException e) {
            throw new IllegalStateException("Impossibile determinare il catalogo del backup", e);
        }
    }

    static String qualificaTabellaPerDatabase(String productName, String catalog, String table) {
        if (table == null || !table.matches("[a-z0-9_]+"))
            throw new IllegalArgumentException("Identificatore SQL non valido");
        String product = productName == null ? "" : productName.toLowerCase(Locale.ROOT);
        if (product.contains("mysql") || product.contains("tidb")) {
            if (catalog == null || catalog.isBlank())
                throw new IllegalArgumentException("Catalogo MySQL/TiDB obbligatorio");
            return "`" + catalog.replace("`", "``") + "`.`" + table + "`";
        }
        return SCHEMA + "." + table;
    }

    private String hashDati() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (DigestOutputStream digestOut = new DigestOutputStream(OutputStream.nullOutputStream(), digest);
                 JsonGenerator generator = mapper.getFactory().createGenerator(digestOut)) {
                generator.setCodec(mapper);
                generator.writeStartObject();
                LinkedHashSet<String> tables = new LinkedHashSet<>(RESET_TABLES);
                tables.addAll(BLOCKER_TABLES);
                tables.addAll(PRESERVED_TABLES);
                for (String table : tables) {
                    if (!tabellaEsiste(table)) continue;
                    generator.writeFieldName(table);
                    generator.writeStartArray();
                    try (java.util.stream.Stream<Map<String,Object>> rows =
                            jdbc.queryForStream("SELECT * FROM " + q(table) + " ORDER BY id", new ColumnMapRowMapper())) {
                        rows.forEach(row -> {
                            try { generator.writeObject(row); }
                            catch (IOException ex) { throw new java.io.UncheckedIOException(ex); }
                        });
                    }
                    generator.writeEndArray();
                }
                generator.writeEndObject();
                generator.flush();
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception e) {
            throw new IllegalStateException("Impossibile calcolare impronta dati reset in streaming", e);
        }
    }

    private String hashPreservati() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (DigestOutputStream digestOut = new DigestOutputStream(OutputStream.nullOutputStream(), digest);
                 JsonGenerator generator = mapper.getFactory().createGenerator(digestOut)) {
                generator.setCodec(mapper);
                generator.writeStartObject();
                for (String table : PRESERVED_TABLES) {
                    if (!tabellaEsiste(table)) continue;
                    generator.writeFieldName(table);
                    generator.writeStartArray();
                    try (java.util.stream.Stream<Map<String,Object>> rows =
                            jdbc.queryForStream("SELECT * FROM " + q(table) + " ORDER BY id", new ColumnMapRowMapper())) {
                        rows.forEach(row -> {
                            try { generator.writeObject(row); }
                            catch (IOException ex) { throw new java.io.UncheckedIOException(ex); }
                        });
                    }
                    generator.writeEndArray();
                }
                generator.writeEndObject();
                generator.flush();
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception e) {
            throw new IllegalStateException("Impossibile verificare le tabelle preservate in streaming", e);
        }
    }

    private String token(Map<String, Long> counts) {
        long expires = Instant.now().plusSeconds(TOKEN_TTL_SECONDS).getEpochSecond();
        String payload = expires + "|" + attore() + "|" + sha256(counts.toString() + "|" + hashDati());
        return Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8))
            + "." + firma(payload);
    }

    public void validaTokenPreview(String token) {
        if (token == null || token.isBlank() || jwtSecret == null || jwtSecret.length() < 32)
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "BACKUP_PREVIEW_INVALID: token anteprima mancante o configurazione firma non valida.");
        try {
            String[] parts = token.split("\\.", 2);
            String payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
            String[] fields = payload.split("\\|", 3);
            if (fields.length != 3 || Instant.now().getEpochSecond() > Long.parseLong(fields[0])
                    || !MessageDigestSupport.equal(parts[1], firma(payload)) || !fields[1].equals(attore()))
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "BACKUP_PREVIEW_INVALID: token scaduto o non appartenente all'admin corrente.");
        } catch (ResponseStatusException ex) { throw ex; }
        catch (Exception ex) { throw new ResponseStatusException(HttpStatus.FORBIDDEN, "BACKUP_PREVIEW_INVALID: token anteprima non valido."); }
    }

    private void verificaToken(String token, Map<String, Long> counts) {
        String fingerprint = sha256(counts.toString() + "|" + hashDati());
        verificaToken(token, counts, fingerprint);
    }

    private void verificaToken(String token, Map<String, Long> counts, String fingerprint) {
        if (token == null || token.isBlank() || jwtSecret == null || jwtSecret.length() < 32)
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Token preview non valido o JWT_SECRET non configurato in modo sicuro.");
        try {
            String[] parts = token.split("\\.", 2);
            String payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
            String[] fields = payload.split("\\|", 3);
            long expiry = Long.parseLong(fields[0]);
            if (fields.length != 3 || Instant.now().getEpochSecond() > expiry
                    || !MessageDigestSupport.equal(parts[1], firma(payload))
                    || !fields[1].equals(attore())
                    || !fields[2].equals(fingerprint))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Token scaduto o conteggi modificati: generare una nuova anteprima.");
        } catch (ResponseStatusException e) { throw e; }
        catch (Exception e) { throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Token preview non valido."); }
    }

    private String firma(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(jwtSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) { throw new IllegalStateException("Firma preview non disponibile", e); }
    }

    String hashBackup(byte[] value) {
        return sha256Bytes(value);
    }

    boolean backupCompleto(byte[] value) {
        BackupProof proof = backupProofs.get(chiaveBackup(sha256Bytes(value)));
        return proof != null && proof.expiresAt() >= Instant.now().getEpochSecond();
    }

    private String chiaveBackup(String hash) {
        return hash + ":" + attore();
    }

    private String sha256Bytes(byte[] value) {
        try {
            return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(value));
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    private String sha256(Object value) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(String.valueOf(value).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    private void put(ZipOutputStream zip, String name, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(name)); zip.write(data); zip.closeEntry();
    }
    private String attore() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return auth == null ? "unknown" : auth.getName();
    }
    private static final class MessageDigestSupport {
        static boolean equal(String a, String b) {
            return java.security.MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
        }
    }
}