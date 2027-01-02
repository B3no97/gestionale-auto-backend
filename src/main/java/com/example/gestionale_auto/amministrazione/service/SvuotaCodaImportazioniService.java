package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.repository.*;
import com.example.gestionale_auto.iva.repository.ProvaPagamentoDocumentoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Operazione distruttiva circoscritta alle sole righe e ai file temporanei della coda di importazione. */
@Service
@RequiredArgsConstructor
public class SvuotaCodaImportazioniService {
    public static final String CONFERMA = "SVUOTA CODA IMPORTAZIONI";
    private static final long TOKEN_TTL_SECONDS = 300;
    private static final Duration TEMP_MIN_AGE = Duration.ofHours(1);

    private final ImportazioneDocumentaleRepository importazioni;
    private final ImportazioneZipBatchRepository batches;
    private final ImportazioneZipBatchVoceRepository voci;
    private final ImportazioneZipOrphanScanRepository orphanScans;
    private final AllegatoAmministrativoRepository allegati;
    private final ProvaPagamentoDocumentoRepository provePagamento;
    private final StorageDocumentiService storage;
    private final ResetAdminAuthorizationService adminAuthorization;

    private record Preview(String username, Map<String, Long> counts, Instant expiresAt) {}
    private final Map<String, Preview> previews = new ConcurrentHashMap<>();

    @Transactional(readOnly = true)
    public Anteprima anteprima() {
        Authentication auth = authentication();
        requireAdmin(auth);
        Map<String, Long> counts = counts();
        String token = UUID.randomUUID().toString();
        previews.put(token, new Preview(auth.getName(), counts, Instant.now().plusSeconds(TOKEN_TTL_SECONDS)));
        previews.entrySet().removeIf(e -> e.getValue().expiresAt().isBefore(Instant.now()));
        return new Anteprima(token, counts, totale(counts),
            Instant.now().plusSeconds(TOKEN_TTL_SECONDS), "Saranno eliminate solo le righe della coda e i file temporanei non collegati a documenti definitivi.");
    }

    @Transactional
    public Esito esegui(String conferma, String previewToken) {
        Authentication auth = authentication();
        requireAdmin(auth);
        if (!CONFERMA.equals(conferma))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "CONFERMA_ESPLICITA_RICHIESTA: digitare esattamente " + CONFERMA + ".");
        if (previewToken == null || previewToken.isBlank())
            throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED, "ANTEPRIMA_RICHIESTA: generare una nuova anteprima prima di svuotare la coda.");

        Preview preview = previews.get(previewToken);
        if (preview == null || !preview.username().equals(auth.getName()) || preview.expiresAt().isBefore(Instant.now()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "ANTEPRIMA_SCADUTA_O_NON_VALIDA: ripetere l'anteprima come amministratore.");
        Map<String, Long> current = counts();
        if (!current.equals(preview.counts()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "CODA_MODIFICATA: i conteggi sono cambiati dopo l'anteprima. Ripetere l'operazione.");

        if (totale(current) == 0) {
            previews.remove(previewToken);
            return new Esito("NO_OP", current, 0, 0, 0, 0, "La coda è già vuota; nessun dato è stato modificato.");
        }

        List<ImportazioneDocumentale> rows = importazioni.findAll();
        Set<String> definitiveStorage = new HashSet<>();
        allegati.findAll().stream().map(a -> a.getPercorsoStorage()).filter(Objects::nonNull).forEach(definitiveStorage::add);
        provePagamento.findAll().stream().map(p -> p.getPercorsoProva()).filter(Objects::nonNull).forEach(definitiveStorage::add);

        int filesDeleted = 0;
        int filesPreserved = 0;
        Set<String> paths = new LinkedHashSet<>();
        Set<String> protectedPaths = new HashSet<>(definitiveStorage);
        rows.stream().filter(row -> row.getDocumentoId() != null
                || row.getStato() == ImportazioneDocumentale.Stato.REGISTRATA)
            .map(ImportazioneDocumentale::getPercorsoStorage).filter(Objects::nonNull).forEach(protectedPaths::add);
        for (ImportazioneDocumentale row : rows) {
            String path = row.getPercorsoStorage();
            // Un path condiviso con una riga registrata o un allegato/prova definitiva non si elimina mai.
            if (path == null || path.isBlank() || protectedPaths.contains(path)) {
                if (path != null && !path.isBlank()) filesPreserved++;
                continue;
            }
            paths.add(path);
        }
        for (String path : paths) {
            try {
                storage.eliminaStrict(path);
                filesDeleted++;
            } catch (Exception ex) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "STORAGE_DELETE_FAILED: impossibile eliminare un file temporaneo della coda; righe DB non eliminate. Dettaglio: " + ex.getClass().getSimpleName());
            }
        }

        int deletedImports = rows.size();
        int deletedEntries = (int) voci.count();
        int deletedBatches = (int) batches.count();
        int deletedOrphanScans = (int) orphanScans.count();
        voci.deleteAllInBatch();
        batches.deleteAllInBatch();
        orphanScans.deleteAllInBatch();
        importazioni.deleteAllInBatch();
        int temporaryFiles = eliminaTemporaneiScaduti();

        previews.remove(previewToken);
        Map<String, Long> deleted = new LinkedHashMap<>();
        deleted.put("importazioni_documentali", (long) deletedImports);
        deleted.put("importazioni_zip_batch_voci", (long) deletedEntries);
        deleted.put("importazioni_zip_batch", (long) deletedBatches);
        deleted.put("importazioni_zip_orphan_scan", (long) deletedOrphanScans);
        return new Esito("COMPLETATO", deleted, filesDeleted, filesPreserved, temporaryFiles,
            deletedImports + deletedEntries + deletedBatches + deletedOrphanScans,
            "Coda svuotata. Documenti definitivi, allegati, IVA, liquidazioni, anagrafiche e veicoli non sono stati modificati.");
    }

    private Map<String, Long> counts() {
        Map<String, Long> result = new LinkedHashMap<>();
        for (ImportazioneDocumentale.Stato stato : ImportazioneDocumentale.Stato.values())
            result.put("importazioni_" + stato.name(), importazioni.countByStato(stato));
        result.put("importazioni_documentali_totale", importazioni.count());
        result.put("importazioni_zip_batch_voci", voci.count());
        result.put("importazioni_zip_batch", batches.count());
        result.put("importazioni_zip_orphan_scan", orphanScans.count());
        result.put("file_temporanei_scaduti", (long) contaTemporaneiScaduti());
        return result;
    }

    private int contaTemporaneiScaduti() {
        Path dir = Path.of(System.getProperty("java.io.tmpdir"));
        Instant cutoff = Instant.now().minus(TEMP_MIN_AGE);
        try (var files = Files.list(dir)) {
            return (int) files.filter(p -> p.getFileName().toString().startsWith("vecto-documento-"))
                .filter(p -> { try { return Files.getLastModifiedTime(p).toInstant().isBefore(cutoff); } catch (Exception e) { return false; } }).count();
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "TEMP_FILE_SCAN_FAILED: conteggio file temporanei non disponibile.");
        }
    }

    private long totale(Map<String, Long> counts) {
        return counts.getOrDefault("importazioni_documentali_totale", 0L)
            + counts.getOrDefault("importazioni_zip_batch_voci", 0L)
            + counts.getOrDefault("importazioni_zip_batch", 0L)
            + counts.getOrDefault("importazioni_zip_orphan_scan", 0L)
            + counts.getOrDefault("file_temporanei_scaduti", 0L);
    }

    private int eliminaTemporaneiScaduti() {
        Path dir = Path.of(System.getProperty("java.io.tmpdir"));
        Instant cutoff = Instant.now().minus(TEMP_MIN_AGE);
        try (var files = Files.list(dir)) {
            int[] deleted = {0};
            files.filter(p -> p.getFileName().toString().startsWith("vecto-documento-"))
                .filter(p -> { try { return Files.getLastModifiedTime(p).toInstant().isBefore(cutoff); } catch (Exception e) { return false; } })
                .forEach(p -> { try { if (Files.deleteIfExists(p)) deleted[0]++; } catch (Exception e) { throw new IllegalStateException("Pulizia file temporaneo fallita", e); } });
            return deleted[0];
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "TEMP_FILE_CLEANUP_FAILED: pulizia file temporanei non completata.");
        }
    }

    private Authentication authentication() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal()))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "AUTHENTICATION_REQUIRED");
        return auth;
    }

    private void requireAdmin(Authentication auth) {
        if (!adminAuthorization.isAdmin(auth))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "ADMIN_REQUIRED: operazione riservata a un amministratore attivo.");
    }

    public record Anteprima(String previewToken, Map<String, Long> conteggi, long totale, Instant scadeIl, String avviso) {}
    public record Esito(String esito, Map<String, Long> eliminati, int fileStorageEliminati, int fileStoragePreservati,
                        int fileTemporaneiEliminati, int totaleRigheEliminate, String messaggio) {}
}