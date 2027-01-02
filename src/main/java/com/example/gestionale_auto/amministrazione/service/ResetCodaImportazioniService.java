package com.example.gestionale_auto.amministrazione.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class ResetCodaImportazioniService {
    private static final String CONFERMA = "RESET CODA IMPORTAZIONI";
    private static final long TTL_SECONDS = 300;
    private static final List<String> TABLES = List.of(
        "importazioni_zip_batch_voci", "importazioni_zip_batch",
        "importazioni_zip_orphan_scan", "importazioni_documentali"
    );

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final StorageDocumentiService storage;
    private final PlatformTransactionManager transactionManager;

    @Value("${jwt.secret:}")
    private String jwtSecret;

    public Map<String,Object> anteprima() {
        Map<String,Long> counts = conteggi();
        String fingerprint = fingerprint();
        String token = creaToken(fingerprint);
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("conteggi", counts);
        result.put("importazioniPerStato", stati());
        result.put("fileTemporaneiRiferiti", contaFileTemporanei());
        result.put("recordCollegatiADocumenti", contaCollegati());
        result.put("scadenzaToken", Instant.now().plusSeconds(TTL_SECONDS).toString());
        result.put("previewToken", token);
        result.put("confermaRichiesta", CONFERMA);
        result.put("preservati", List.of("admin_documenti", "admin_documenti_allegati", "IVA e registrazioni",
            "liquidazioni, margine, F24, prove pagamento", "anagrafiche, veicoli, utenti, configurazioni"));
        return result;
    }

    public Map<String,Object> esegui(String conferma, String previewToken) {
        if (!CONFERMA.equals(conferma))
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Inserire esattamente: " + CONFERMA);
        verificaToken(previewToken, fingerprint());
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_SERIALIZABLE);
        ResetData data = tx.execute(status -> {
            String current = fingerprint();
            verificaToken(previewToken, current);
            Map<String,Long> before = conteggi();
            List<String> deletePaths = new ArrayList<>();
            List<String> protectedPaths = new ArrayList<>();
            for (Map<String,Object> row : jdbc.queryForList(
                    "SELECT percorso_storage, documento_id FROM importazioni_documentali WHERE percorso_storage IS NOT NULL")) {
                String path = Objects.toString(row.get("percorso_storage"), "");
                if (path.isBlank()) continue;
                if (row.get("documento_id") != null || pathReferencedByPermanentData(path)) protectedPaths.add(path);
                else deletePaths.add(path);
            }
            for (Map<String,Object> row : jdbc.queryForList(
                    "SELECT percorso_archivio FROM importazioni_zip_batch WHERE percorso_archivio IS NOT NULL")) {
                String path = Objects.toString(row.get("percorso_archivio"), "");
                if (!path.isBlank() && !pathReferencedByPermanentData(path)) deletePaths.add(path);
                else if (!path.isBlank()) protectedPaths.add(path);
            }
            List<String> uniqueDelete = deletePaths.stream().distinct().toList();
            List<String> uniqueProtected = protectedPaths.stream().distinct().toList();
            // Ordine FK: voci figlie, report orphan indipendenti, coda documentale, batch parent.
            jdbc.update("DELETE FROM importazioni_zip_batch_voci");
            jdbc.update("DELETE FROM importazioni_zip_orphan_scan");
            jdbc.update("DELETE FROM importazioni_documentali");
            jdbc.update("DELETE FROM importazioni_zip_batch");
            Map<String,Long> after = conteggi();
            if (after.values().stream().anyMatch(v -> v != 0L))
                throw new IllegalStateException("Reset coda incompleto: conteggi residui " + after);
            return new ResetData(before, uniqueDelete, uniqueProtected);
        });
        if (data == null) throw new IllegalStateException("Transazione reset coda senza risultato.");
        List<String> orfani = new ArrayList<>();
        int deleted = 0;
        for (String path : data.paths()) {
            try { storage.eliminaStrict(path); deleted++; }
            catch (Exception ex) { orfani.add(path); }
        }
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("esito", orfani.isEmpty() ? (data.before().values().stream().allMatch(v -> v == 0L) ? "NO_OP" : "COMPLETATO") : "COMPLETATO_CON_ORFANI");
        result.put("conteggiPrima", data.before());
        result.put("conteggiDopo", conteggi());
        result.put("storageEliminati", deleted);
        result.put("storageOrfani", orfani);
        result.put("storagePreservatiReferenziati", data.protectedPaths().size());
        result.put("retryStorageToken", orfani.isEmpty() ? "" : creaRetryToken(orfani));
        result.put("documentiEAllegatiDefinitiviPreservati", true);
        return result;
    }

    public Map<String,Object> retryStorage(String retryToken) {
        List<String> paths = leggiRetryToken(retryToken);
        List<String> deleted = new ArrayList<>(), orphans = new ArrayList<>();
        for (String path : paths) {
            if (pathReferencedByPermanentData(path))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Retry bloccato: oggetto ancora referenziato da dati definitivi.");
            try { storage.eliminaStrict(path); deleted.add(path); }
            catch (Exception ex) { orphans.add(path); }
        }
        return Map.of("storageEliminati", deleted, "storageOrfani", orphans,
            "retryStorageToken", orphans.isEmpty() ? "" : creaRetryToken(orphans));
    }

    private record ResetData(Map<String,Long> before, List<String> paths, List<String> protectedPaths) {}

    private Map<String,Long> conteggi() {
        Map<String,Long> result = new LinkedHashMap<>();
        for (String table : TABLES)
            result.put(table, jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class));
        return result;
    }

    private Map<String,Long> stati() {
        Map<String,Long> result = new LinkedHashMap<>();
        for (String state : List.of("DA_REVISIONARE","REGISTRATA","IGNORATA","ERRORE","ARCHIVIATA"))
            result.put(state, jdbc.queryForObject("SELECT COUNT(*) FROM importazioni_documentali WHERE stato = ?", Long.class, state));
        return result;
    }

    private long contaFileTemporanei() {
        Long queue = jdbc.queryForObject("SELECT COUNT(*) FROM importazioni_documentali WHERE percorso_storage IS NOT NULL", Long.class);
        Long batches = jdbc.queryForObject("SELECT COUNT(*) FROM importazioni_zip_batch WHERE percorso_archivio IS NOT NULL", Long.class);
        return (queue == null ? 0 : queue) + (batches == null ? 0 : batches);
    }

    private long contaCollegati() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM importazioni_documentali WHERE documento_id IS NOT NULL", Long.class);
    }

    private boolean pathReferencedByPermanentData(String path) {
        Long docs = jdbc.queryForObject("SELECT COUNT(*) FROM admin_documenti_allegati WHERE percorso_storage = ?", Long.class, path);
        Long proofs = jdbc.queryForObject("SELECT COUNT(*) FROM iva_prove_pagamento_documento WHERE percorso_prova = ?", Long.class, path);
        return (docs != null && docs > 0) || (proofs != null && proofs > 0);
    }

    private String fingerprint() {
        try {
            List<Object> snapshot = new ArrayList<>();
            snapshot.add(conteggi());
            snapshot.add(stati());
            snapshot.add(jdbc.queryForList("SELECT id, stato, percorso_storage, documento_id, sha256, dimensione_bytes, modificato_il FROM importazioni_documentali ORDER BY id"));
            snapshot.add(jdbc.queryForList("SELECT id, percorso_archivio, hash_archivio, stato, totale_voci, voci_completate, voci_errore, voci_ignorate FROM importazioni_zip_batch ORDER BY id"));
            snapshot.add(jdbc.queryForList("SELECT id, batch_id, percorso_entry, importazione_id, stato FROM importazioni_zip_batch_voci ORDER BY id"));
            snapshot.add(jdbc.queryForList("SELECT id, report_sha256 FROM importazioni_zip_orphan_scan ORDER BY id"));
            return sha256(mapper.writeValueAsString(snapshot));
        } catch (Exception e) { throw new IllegalStateException("Impossibile calcolare fingerprint coda importazioni.", e); }
    }

    private String creaToken(String fingerprint) {
        long expires = Instant.now().plusSeconds(TTL_SECONDS).getEpochSecond();
        String payload = expires + "|" + attore() + "|" + fingerprint;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + "." + firma(payload);
    }

    private void verificaToken(String token, String currentFingerprint) {
        if (jwtSecret == null || jwtSecret.length() < 32 || token == null || token.isBlank())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "RESET_CODA_TOKEN_INVALID: token assente o firma non configurata.");
        try {
            String[] parts = token.split("\\.", 2);
            String payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
            String[] fields = payload.split("\\|", 3);
            if (parts.length != 2 || fields.length != 3 || Instant.now().getEpochSecond() > Long.parseLong(fields[0])
                    || !MessageDigest.isEqual(firma(payload).getBytes(StandardCharsets.UTF_8), parts[1].getBytes(StandardCharsets.UTF_8))
                    || !fields[1].equals(attore()))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "RESET_CODA_TOKEN_EXPIRED_OR_ADMIN_CHANGED: ricaricare l'anteprima.");
            if (!fields[2].equals(currentFingerprint))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "RESET_CODA_DATA_CHANGED: ricaricare l'anteprima.");
        } catch (ResponseStatusException e) { throw e; }
        catch (Exception e) { throw new ResponseStatusException(HttpStatus.FORBIDDEN, "RESET_CODA_TOKEN_INVALID: token non valido."); }
    }

    private String creaRetryToken(List<String> paths) {
        long expires = Instant.now().plusSeconds(86400).getEpochSecond();
        String payload = expires + "|" + attore() + "|" + Base64.getUrlEncoder().withoutPadding()
            .encodeToString(String.join("\n", paths).getBytes(StandardCharsets.UTF_8));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + "." + firma(payload);
    }

    private List<String> leggiRetryToken(String token) {
        try {
            String[] parts = token.split("\\.", 2);
            String payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
            String[] fields = payload.split("\\|", 3);
            if (fields.length != 3 || Instant.now().getEpochSecond() > Long.parseLong(fields[0])
                    || !fields[1].equals(attore()) || !MessageDigest.isEqual(firma(payload).getBytes(StandardCharsets.UTF_8), parts[1].getBytes(StandardCharsets.UTF_8)))
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "RESET_CODA_RETRY_TOKEN_INVALID: token scaduto o non valido.");
            List<String> paths = Arrays.stream(new String(Base64.getUrlDecoder().decode(fields[2]), StandardCharsets.UTF_8).split("\\n"))
                .filter(s -> !s.isBlank()).distinct().toList();
            if (paths.isEmpty() || paths.size() > 500) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "RESET_CODA_RETRY_EMPTY: nessun percorso.");
            return paths;
        } catch (ResponseStatusException e) { throw e; }
        catch (Exception e) { throw new ResponseStatusException(HttpStatus.FORBIDDEN, "RESET_CODA_RETRY_TOKEN_INVALID: token non valido."); }
    }

    private String firma(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(jwtSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) { throw new IllegalStateException("Firma token reset coda non disponibile.", e); }
    }

    private String sha256(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }

    private String attore() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return auth == null ? "unknown" : auth.getName();
    }
}