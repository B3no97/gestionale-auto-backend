package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ImportazioneConfermaRequest;
import com.example.gestionale_auto.amministrazione.dto.DocumentoRequest;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneBozzaFatturaRequest;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneBozzaFatturaResponse;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneCodaView;
import com.example.gestionale_auto.amministrazione.dto.ImportazionePreview;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneZipElemento;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneZipAnteprimaResponse;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.repository.ImportazioneDocumentaleRepository;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashMap;
import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

@Service
@RequiredArgsConstructor
@Slf4j
public class CodaImportazioniService {
    private final ImportazioneDocumentoService parser;
    private final ImportazioneZipService zip;
    private final ImportazioneAutomaticaService automazione;
    private final ImportazioneDocumentaleRepository repository;
    private final DocumentoAmministrativoRepository documenti;
    private final StorageDocumentiService storage;
    private final ObjectMapper objectMapper;

    @Transactional
    public ImportazioneCodaView acquisisci(MultipartFile file) throws IOException {
        ImportazionePreview preview = parser.analizza(file);
        return salva(file, preview, null, true, false, null, null);
    }

    /**
     * Nessuna transazione batch: ogni repository.save apre/chiude la propria
     * transazione e il DOM/preview della singola fattura può essere rilasciato
     * prima che venga letta l'entry successiva.
     */
    public List<ImportazioneCodaView> acquisisciZip(MultipartFile archivio) throws IOException {
        List<ImportazioneCodaView> risultati = new java.util.ArrayList<>();
        String batchId = sha256(archivio);
        zip.processa(archivio, voce -> {
            try {
                if (voce.preview() == null || voce.file() == null) {
                    risultati.add(salvaErrore(voce.nomeFile(), voce.errore(), batchId, voce.percorsoEntry()));
                } else {
                    risultati.add(salva(voce.file(), voce.preview(), null, true, true, batchId, voce.percorsoEntry()));
                }
            } catch (RuntimeException e) {
                Throwable causa = e;
                while (causa.getCause() != null && causa.getCause() != causa) causa = causa.getCause();
                log.warn("Importazione ZIP non completata: fase=archiviazione_entry, eccezione={}, causaRadice={}, httpStatus={}",
                    e.getClass().getSimpleName(), causa.getClass().getSimpleName(),
                    e instanceof ResponseStatusException response ? response.getStatusCode().value() : 0);
                String messaggio = e instanceof ResponseStatusException response && response.getReason() != null
                    ? response.getReason() : "Impossibile archiviare il file XML estratto: verificare i log tecnici Storage/DB.";
                risultati.add(salvaErrore(voce.nomeFile(), messaggio, batchId, voce.percorsoEntry()));
            }
        });
        return risultati;
    }

    /** Persiste una singola entry ZIP: usato dal coordinatore riprendibile con checkpoint per percorso. */
    public ImportazioneCodaView acquisisciZipEntry(ImportazioneZipService.VoceZip voce, String batchId) {
        if (voce.preview() == null || voce.file() == null)
            return salvaErrore(voce.nomeFile(), voce.errore(), batchId, voce.percorsoEntry());
        return salva(voce.file(), voce.preview(), null, true, true, batchId, voce.percorsoEntry());
    }

    @Transactional(readOnly = true)
    public ImportazioneZipAnteprimaResponse anteprimaZip(MultipartFile archivio) throws IOException {
        List<ImportazioneZipElemento> elementi = new java.util.ArrayList<>();
        ImportazioneZipService.Statistiche statistiche = zip.processa(archivio, voce ->
            elementi.add(new ImportazioneZipElemento(voce.nomeFile(), voce.percorsoEntry(), voce.preview(), voce.errore())));
        return new ImportazioneZipAnteprimaResponse(sha256(archivio), statistiche.entries(),
            statistiche.fileXml(), statistiche.metadataIgnorati(), statistiche.documentiAnalizzati(),
            statistiche.errori(), elementi);
    }

    @Transactional(readOnly = true)
    public List<ImportazioneCodaView> coda() {
        return repository.findTop100ByStatoInOrderByCreatoIlDesc(List.of(
            ImportazioneDocumentale.Stato.DA_REVISIONARE,
            ImportazioneDocumentale.Stato.ERRORE
        )).stream().map(elemento -> vista(elemento, true, true)).toList();
    }


    @Transactional(readOnly = true)
    public ImportazioneBozzaFatturaResponse leggiBozzaFattura(Long id) {
        ImportazioneDocumentale elemento = repository.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Importazione non trovata"));
        if (elemento.getStato() != ImportazioneDocumentale.Stato.DA_REVISIONARE)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La bozza è disponibile soltanto durante la revisione.");
        JsonNode draft = leggiRootAnteprima(elemento).path("bozzaFattura");
        if (!draft.isObject()) return new ImportazioneBozzaFatturaResponse(id, 0, null, null, Map.of(), null, null);
        return rispostaBozzaFattura(id, draft);
    }

    @Transactional
    public ImportazioneBozzaFatturaResponse salvaBozzaFattura(Long id, ImportazioneBozzaFatturaRequest request) {
        ImportazioneDocumentale elemento = repository.findByIdForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Importazione non trovata"));
        if (elemento.getStato() != ImportazioneDocumentale.Stato.DA_REVISIONARE)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Non è possibile modificare una fattura già confermata o archiviata.");
        ObjectNode root = leggiRootAnteprima(elemento);
        JsonNode existing = root.path("bozzaFattura");
        long version = existing.path("versione").asLong(0);
        if (request.versioneAttesa() != version)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La bozza è stata modificata da un'altra sessione. Ricaricare la versione corrente.");
        validaBozzaFattura(request.documento(), request.direzione());
        Map<String, String> origins = request.originiCampo() == null ? Map.of() : request.originiCampo();
        Set<String> allowedFields = Set.of("tipo", "numeroDocumento", "dataDocumento", "dataScadenza",
            "anagraficaId", "imponibile", "imposta", "totale", "valuta", "descrizione", "direzione");
        for (var entry : origins.entrySet()) {
            if (!allowedFields.contains(entry.getKey()) || entry.getValue() == null
                    || !Set.of("XML", "OCR", "REGOLA", "MANUALE", "INVENTARIO", "NON_DOCUMENTATO").contains(entry.getValue()))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Origine campo non ammessa: " + entry.getKey());
        }
        ObjectNode draft = root.putObject("bozzaFattura");
        draft.put("versione", version + 1);
        draft.set("documento", objectMapper.valueToTree(request.documento()));
        draft.put("direzione", request.direzione());
        draft.set("originiCampo", objectMapper.valueToTree(origins));
        draft.put("salvataIl", Instant.now().toString());
        draft.put("salvataDa", utenteCorrente());
        elemento.setAnteprimaJson(serializza(root));
        repository.save(elemento);
        return rispostaBozzaFattura(id, draft);
    }

    @Transactional
    public DocumentoAmministrativo confermaBozzaFattura(Long id, long versioneAttesa) throws IOException {
        ImportazioneDocumentale elemento = repository.findByIdForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Importazione non trovata"));
        String marker = "\"importazioneCodaId\":" + elemento.getId() + ",";
        DocumentoAmministrativo giaCreato = documenti.findFirstByDatiEstrattiContaining(marker).orElse(null);
        if (giaCreato != null) {
            collegaDocumentoRegistrato(elemento, giaCreato);
            return giaCreato;
        }
        if (elemento.getStato() != ImportazioneDocumentale.Stato.DA_REVISIONARE)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "L'importazione non è più disponibile per la conferma.");
        if (elemento.getPercorsoStorage() == null)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Il file originale non è disponibile.");
        ObjectNode root = leggiRootAnteprima(elemento);
        JsonNode draft = root.path("bozzaFattura");
        if (!draft.isObject())
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Salvare prima la bozza della fattura.");
        if (draft.path("versione").asLong(0) != versioneAttesa)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Versione bozza non aggiornata. Ricaricare prima di confermare.");
        DocumentoRequest documento;
        try { documento = objectMapper.treeToValue(draft.path("documento"), DocumentoRequest.class); }
        catch (Exception e) { throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Dati bozza fattura non validi."); }
        String direzione = draft.path("direzione").asText("");
        validaBozzaFattura(documento, direzione);
        if (!"ACQUISTO".equals(direzione) && !"VENDITA".equals(direzione))
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "La direzione deve essere confermata come acquisto o vendita.");
        DocumentoRequest definitivo = new DocumentoRequest(documento.tipo(), DocumentoAmministrativo.Stato.REGISTRATO,
            documento.numeroDocumento(), documento.dataDocumento(), documento.dataScadenza(), documento.anagraficaId(),
            documento.imponibile(), documento.imposta(), documento.totale(), documento.valuta(), documento.descrizione());
        root.put("direzioneConfermata", direzione);
        // Il documento definitivo viene creato a partire dalla bozza corrente:
        // marca la revisione tecnica come allineata al payload appena validato,
        // evitando che il reload lo segnali stale solo perché manca il marker
        // introdotto dalla rianalisi periodica.
        root.put("rianalisiSnapshotVersione", 4);
        root.put("rianalisiSnapshotIl", Instant.now().toString());
        root.put("confermatoSingolarmenteDa", utenteCorrente());
        root.put("confermatoSingolarmenteIl", Instant.now().toString());
        byte[] contenuto = storage.leggi(elemento.getPercorsoStorage());
        MultipartFile file = new FileMemoriaMultipartFile(elemento.getNomeOriginale(), elemento.getTipoContenuto(), contenuto);
        ImportazioneConfermaRequest request = new ImportazioneConfermaRequest(definitivo, serializza(root));
        DocumentoAmministrativo documentoCreato = automazione.conferma(file, aggiungiMarkerIdempotenza(elemento, request));
        collegaDocumentoRegistrato(elemento, documentoCreato);
        return documentoCreato;
    }

    /**
     * Acquisizione usata esclusivamente dalla conferma unificata: le scritture
     * documentali restano nella transazione chiamante e vengono annullate se l'IVA fallisce.
     */
    @Transactional
    public DocumentoAmministrativo confermaBozzaFatturaUnificata(Long id, long versioneAttesa) throws IOException {
        ImportazioneDocumentale elemento = repository.findByIdForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Importazione non trovata"));
        String marker = "\"importazioneCodaId\":" + elemento.getId() + ",";
        DocumentoAmministrativo giaCreato = documenti.findFirstByDatiEstrattiContaining(marker).orElse(null);
        if (giaCreato != null) {
            collegaDocumentoRegistratoDopoCommit(elemento, giaCreato);
            return giaCreato;
        }
        if (elemento.getStato() != ImportazioneDocumentale.Stato.DA_REVISIONARE)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "L'importazione non è più disponibile per la conferma.");
        if (elemento.getPercorsoStorage() == null)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "File originale non disponibile: recuperare l'allegato prima di confermare.");

        ObjectNode root = leggiRootAnteprima(elemento);
        JsonNode draft = root.path("bozzaFattura");
        if (!draft.isObject())
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Salvare prima la bozza della fattura.");
        if (draft.path("versione").asLong(0) != versioneAttesa)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Versione bozza non aggiornata. Ricaricare prima di confermare.");
        DocumentoRequest documento;
        try {
            documento = objectMapper.treeToValue(draft.path("documento"), DocumentoRequest.class);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Dati bozza fattura non validi.");
        }
        String direzione = draft.path("direzione").asText("");
        validaBozzaFattura(documento, direzione);
        if (!"ACQUISTO".equals(direzione) && !"VENDITA".equals(direzione))
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "La direzione deve essere confermata come acquisto o vendita prima della conferma IVA.");
        DocumentoRequest definitivo = new DocumentoRequest(documento.tipo(), DocumentoAmministrativo.Stato.REGISTRATO,
            documento.numeroDocumento(), documento.dataDocumento(), documento.dataScadenza(), documento.anagraficaId(),
            documento.imponibile(), documento.imposta(), documento.totale(), documento.valuta(), documento.descrizione());
        root.put("direzioneConfermata", direzione);
        // Il documento definitivo viene creato a partire dalla bozza corrente:
        // marca la revisione tecnica come allineata al payload appena validato,
        // evitando che il reload lo segnali stale solo perché manca il marker
        // introdotto dalla rianalisi periodica.
        root.put("rianalisiSnapshotVersione", 4);
        root.put("rianalisiSnapshotIl", Instant.now().toString());
        root.put("confermatoSingolarmenteDa", utenteCorrente());
        root.put("confermatoSingolarmenteIl", Instant.now().toString());
        byte[] contenuto = storage.leggi(elemento.getPercorsoStorage());
        MultipartFile file = new FileMemoriaMultipartFile(elemento.getNomeOriginale(), elemento.getTipoContenuto(), contenuto);
        ImportazioneConfermaRequest request = new ImportazioneConfermaRequest(definitivo, serializza(root));
        DocumentoAmministrativo creato = parser.conferma(file, aggiungiMarkerIdempotenza(elemento, request));
        collegaDocumentoRegistratoDopoCommit(elemento, creato);
        return creato;
    }

    private void collegaDocumentoRegistratoDopoCommit(ImportazioneDocumentale elemento, DocumentoAmministrativo documento) {
        String percorsoTemporaneo = elemento.getPercorsoStorage();
        elemento.setPercorsoStorage(null);
        elemento.setStato(ImportazioneDocumentale.Stato.REGISTRATA);
        elemento.setDocumentoId(documento.getId());
        repository.save(elemento);
        if (percorsoTemporaneo != null && !percorsoTemporaneo.isBlank()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    storage.elimina(percorsoTemporaneo);
                }
            });
        }
    }

    private ObjectNode leggiRootAnteprima(ImportazioneDocumentale elemento) {
        try {
            JsonNode parsed = elemento.getAnteprimaJson() == null ? objectMapper.createObjectNode()
                : objectMapper.readTree(elemento.getAnteprimaJson());
            return parsed instanceof ObjectNode object ? object : objectMapper.createObjectNode();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Anteprima importazione non leggibile.");
        }
    }

    private ImportazioneBozzaFatturaResponse rispostaBozzaFattura(Long id, JsonNode draft) {
        DocumentoRequest documento = null;
        if (draft.path("documento").isObject()) {
            try { documento = objectMapper.treeToValue(draft.path("documento"), DocumentoRequest.class); }
            catch (Exception ignored) { /* Il client riceve una bozza vuota e può correggerla. */ }
        }
        Map<String, String> origins = new LinkedHashMap<>();
        draft.path("originiCampo").fields().forEachRemaining(e -> origins.put(e.getKey(), e.getValue().asText()));
        Instant savedAt = draft.path("salvataIl").isTextual() ? Instant.parse(draft.path("salvataIl").asText()) : null;
        return new ImportazioneBozzaFatturaResponse(id, draft.path("versione").asLong(0),
            documento, draft.path("direzione").isTextual() ? draft.path("direzione").asText() : null,
            origins, savedAt, draft.path("salvataDa").asText(null));
    }

    private void validaBozzaFattura(DocumentoRequest documento, String direzione) {
        if (documento == null || documento.tipo() == null || documento.dataDocumento() == null)
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Tipologia e data documento sono obbligatorie.");
        if (direzione == null || !Set.of("ACQUISTO", "VENDITA", "DA_VERIFICARE", "ANOMALIA").contains(direzione))
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Direzione documento non valida.");
        if (documento.tipo() == DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO && "VENDITA".equals(direzione)
                || documento.tipo() == DocumentoAmministrativo.Tipo.FATTURA_VENDITA && "ACQUISTO".equals(direzione))
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "La direzione non è coerente con la tipologia fattura.");
        for (BigDecimal amount : new BigDecimal[] { documento.imponibile(), documento.imposta(), documento.totale() }) {
            if (amount != null && amount.signum() < 0)
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Gli importi del documento non possono essere negativi.");
        }
    }

    private String serializza(ObjectNode root) {
        try { return objectMapper.writeValueAsString(root); }
        catch (IOException e) { throw new IllegalStateException("Impossibile salvare la bozza fattura.", e); }
    }


    @Transactional
    public DocumentoAmministrativo conferma(Long id, ImportazioneConfermaRequest request) throws IOException {
        ImportazioneDocumentale elemento = repository.findByIdForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Importazione non trovata"));
        if (elemento.getStato() != ImportazioneDocumentale.Stato.DA_REVISIONARE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "L'importazione non è più disponibile per la conferma");
        }
        if (elemento.getPercorsoStorage() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Il file originale non è disponibile");
        }

        String marker = "\"importazioneCodaId\":" + elemento.getId() + ",";
        DocumentoAmministrativo giaCreato = documenti.findFirstByDatiEstrattiContaining(marker).orElse(null);
        if (giaCreato != null) {
            collegaDocumentoRegistrato(elemento, giaCreato);
            return giaCreato;
        }

        byte[] contenuto = storage.leggi(elemento.getPercorsoStorage());
        MultipartFile file = new FileMemoriaMultipartFile(
            elemento.getNomeOriginale(), elemento.getTipoContenuto(), contenuto
        );
        ImportazioneConfermaRequest richiestaConMarker = aggiungiMarkerIdempotenza(
            elemento, completaDatiEstratti(elemento, request));
        DocumentoAmministrativo documento = automazione.conferma(file, richiestaConMarker);
        collegaDocumentoRegistrato(elemento, documento);
        return documento;
    }


    @Transactional
    public void ignora(Long id) {
        ImportazioneDocumentale elemento = repository.findByIdForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Importazione non trovata"));
        if (elemento.getStato() == ImportazioneDocumentale.Stato.IGNORATA) {
            return;
        }
        if (elemento.getStato() != ImportazioneDocumentale.Stato.DA_REVISIONARE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Ignora non applicabile: stato corrente " + elemento.getStato()
                    + ". Sono ignorabili soltanto le importazioni DA_REVISIONARE.");
        }
        elemento.setStato(ImportazioneDocumentale.Stato.IGNORATA);
        repository.save(elemento);
    }

    @Transactional(readOnly = true)
    public byte[] pdfVerifica(Long id) throws IOException {
        ImportazioneDocumentale elemento = repository.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Importazione non trovata"));
        if (elemento.getStato() != ImportazioneDocumentale.Stato.DA_REVISIONARE
            || elemento.getPercorsoStorage() == null
            || !elemento.getNomeOriginale().toLowerCase(java.util.Locale.ROOT).endsWith(".xml")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "PDF di verifica disponibile solo per XML in revisione");
        }
        byte[] contenuto = storage.leggi(elemento.getPercorsoStorage());
        return parser.generaPdfVerificaXml(new FileMemoriaMultipartFile(
            elemento.getNomeOriginale(), elemento.getTipoContenuto(), contenuto
        ));
    }

    private ImportazioneCodaView salva(MultipartFile file, ImportazionePreview preview, String errore,
            boolean includiPreview, boolean compattaPreview, String batchId, String percorsoEntry) {
        try {
            String hash = sha256(file);
            for (ImportazioneDocumentale duplicato : repository.findAllBySha256(hash)) {
                if (duplicato.getStato() == ImportazioneDocumentale.Stato.DA_REVISIONARE) {
                    return vista(duplicato, includiPreview, compattaPreview);
                }
                if (duplicato.getStato() == ImportazioneDocumentale.Stato.REGISTRATA) {
                    DocumentoAmministrativo documentoEsistente = duplicato.getDocumentoId() == null
                        ? null : documenti.findById(duplicato.getDocumentoId()).orElse(null);
                    if (documentoEsistente == null || documentoEsistente.getStato() != DocumentoAmministrativo.Stato.ARCHIVIATO) {
                        return vista(duplicato, includiPreview, compattaPreview);
                    }
                }
            }
            String markerHash = "\"importazioneCodaSha256\":\"" + hash + "\"";
            DocumentoAmministrativo documentoAttivo = documenti.findFirstByDatiEstrattiContaining(markerHash).orElse(null);
            if (documentoAttivo != null && documentoAttivo.getStato() != DocumentoAmministrativo.Stato.ARCHIVIATO) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Esiste già un documento attivo con lo stesso hash XML; duplicato impedito.");
            }

            String percorso = storage.salva(file);
            try {
                ImportazioneDocumentale elemento = new ImportazioneDocumentale();
                elemento.setNomeOriginale(nomeSicuro(file.getOriginalFilename()));
                elemento.setTipoContenuto(file.getContentType() == null ? "application/octet-stream" : file.getContentType());
                elemento.setDimensioneBytes(file.getSize());
                elemento.setSha256(hash);
                elemento.setPercorsoStorage(percorso);
                elemento.setStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
                elemento.setAnteprimaJson(objectMapper.writeValueAsString(conMetadatiZip(preview, batchId, percorsoEntry)));
                elemento.setErrore(errore);
                return vista(repository.save(elemento), includiPreview, compattaPreview);
            } catch (IOException | RuntimeException e) {
                storage.elimina(percorso);
                throw e;
            }
        } catch (IOException e) {
            throw new IllegalStateException("Impossibile archiviare l'importazione.", e);
        }
    }

    private ImportazioneCodaView salvaErrore(String nome, String errore, String batchId, String percorsoEntry) {
        ImportazioneDocumentale elemento = new ImportazioneDocumentale();
        elemento.setNomeOriginale(nomeSicuro(nome));
        elemento.setTipoContenuto("application/xml");
        elemento.setDimensioneBytes(0);
        elemento.setStato(ImportazioneDocumentale.Stato.ERRORE);
        elemento.setErrore(errore == null ? "File XML non leggibile." : errore);
        try {
            ObjectNode metadata = objectMapper.createObjectNode();
            ObjectNode vecto = metadata.putObject("_vectoMetadata");
            vecto.put("origine", "ZIP");
            vecto.put("batchId", batchId);
            vecto.put("percorsoEntry", percorsoEntry);
            elemento.setAnteprimaJson(objectMapper.writeValueAsString(metadata));
        } catch (IOException e) {
            throw new IllegalStateException("Impossibile salvare i metadati batch dell'errore ZIP.", e);
        }
        return vista(repository.save(elemento));
    }

    /**
     * Il client riceve anteprime compatte per ridurre la memoria. In conferma,
     * ripristina dal record persistito i blocchi XML completi e conserva gli
     * eventuali metadati aggiunti dal client (direzione confermata, timestamp).
     */
    private void collegaDocumentoRegistrato(ImportazioneDocumentale elemento, DocumentoAmministrativo documento) {
        String percorsoTemporaneo = elemento.getPercorsoStorage();
        elemento.setPercorsoStorage(null);
        elemento.setStato(ImportazioneDocumentale.Stato.REGISTRATA);
        elemento.setDocumentoId(documento.getId());
        repository.save(elemento);
        storage.elimina(percorsoTemporaneo);
    }

    private ImportazioneConfermaRequest aggiungiMarkerIdempotenza(
            ImportazioneDocumentale elemento, ImportazioneConfermaRequest request) {
        try {
            JsonNode root = request.datiEstratti() == null || request.datiEstratti().isBlank()
                ? objectMapper.createObjectNode() : objectMapper.readTree(request.datiEstratti());
            ObjectNode snapshot = root instanceof ObjectNode objectNode
                ? objectNode : objectMapper.createObjectNode();
            snapshot.put("importazioneCodaId", elemento.getId());
            snapshot.put("importazioneCodaSha256", elemento.getSha256() == null ? "" : elemento.getSha256());
            return new ImportazioneConfermaRequest(request.documento(), objectMapper.writeValueAsString(snapshot));
        } catch (IOException e) {
            throw new IllegalStateException("Impossibile aggiungere la chiave idempotente alla conferma.", e);
        }
    }

    private ImportazioneConfermaRequest completaDatiEstratti(
            ImportazioneDocumentale elemento, ImportazioneConfermaRequest request) {
        String originale = elemento.getAnteprimaJson();
        if (originale == null || originale.isBlank()) return request;
        try {
            JsonNode stored = objectMapper.readTree(originale);
            if (!(stored instanceof ObjectNode completo)) return request;
            if (request.datiEstratti() != null && !request.datiEstratti().isBlank()) {
                JsonNode submitted = objectMapper.readTree(request.datiEstratti());
                if (submitted instanceof ObjectNode aggiuntivi) unisciCampiMancanti(completo, aggiuntivi);
            }
            return new ImportazioneConfermaRequest(request.documento(), objectMapper.writeValueAsString(completo));
        } catch (IOException e) {
            throw new IllegalStateException("Impossibile ricostruire i dati estratti completi dalla coda.", e);
        }
    }

    private void unisciCampiMancanti(ObjectNode destinazione, ObjectNode sorgente) {
        var fields = sorgente.fields();
        while (fields.hasNext()) {
            var field = fields.next();
            JsonNode esistente = destinazione.get(field.getKey());
            if (esistente == null) {
                destinazione.set(field.getKey(), field.getValue().deepCopy());
            } else if (esistente instanceof ObjectNode targetObject && field.getValue() instanceof ObjectNode sourceObject) {
                unisciCampiMancanti(targetObject, sourceObject);
            }
        }
    }

    private ImportazionePreview conMetadatiZip(ImportazionePreview preview, String batchId, String percorsoEntry) {
        if (batchId == null || preview == null) return preview;
        java.util.Map<String, Object> campi = new java.util.LinkedHashMap<>(preview.campiDocumento());
        campi.put("_vectoOrigine", "ZIP");
        campi.put("_vectoBatchId", batchId);
        campi.put("_vectoPercorsoEntry", percorsoEntry == null ? "" : percorsoEntry);
        return new ImportazionePreview(preview.formato(), preview.metodoEstrazione(), preview.tipoSuggerito(),
            campi, preview.cedentePrestatore(), preview.cessionarioCommittente(), preview.righe(),
            preview.riepiloghiIva(), preview.pagamenti(), preview.veicolo(), preview.testoEstratto(), preview.avvisi());
    }

    private ImportazioneCodaView vista(ImportazioneDocumentale elemento) {
        return vista(elemento, true, false);
    }

    private ImportazioneCodaView vista(ImportazioneDocumentale elemento, boolean includiPreview) {
        return vista(elemento, includiPreview, false);
    }

    private ImportazioneCodaView vista(ImportazioneDocumentale elemento, boolean includiPreview, boolean compattaPreview) {
        ImportazionePreview preview = null;
        String origine = "", batchId = null, percorsoEntry = null;
        if (elemento.getAnteprimaJson() != null && !elemento.getAnteprimaJson().isBlank()) {
            try {
                JsonNode root = objectMapper.readTree(elemento.getAnteprimaJson());
                JsonNode originale = root.has("_vectoOriginalPreview") ? root.path("_vectoOriginalPreview") : root;
                JsonNode campi = originale.path("campiDocumento");
                JsonNode metadata = root.path("_vectoMetadata");
                origine = campi.path("_vectoOrigine").asText(metadata.path("origine").asText(""));
                batchId = campi.path("_vectoBatchId").asText(metadata.path("batchId").asText(null));
                percorsoEntry = campi.path("_vectoPercorsoEntry").asText(metadata.path("percorsoEntry").asText(null));
                if (includiPreview && !root.has("_vectoMetadata")) {
                    preview = objectMapper.treeToValue(originale, ImportazionePreview.class);
                }
            } catch (IOException e) {
                throw new IllegalStateException("Anteprima importazione non leggibile.", e);
            }
        }
        if (preview != null && compattaPreview) preview = previewCompatta(preview);
        return new ImportazioneCodaView(
            elemento.getId(), elemento.getNomeOriginale(), elemento.getStato().name(),
            preview, elemento.getErrore(), elemento.getDocumentoId(), elemento.getCreatoIl(),
            elemento.getSha256(), elemento.getDimensioneBytes(), origine, batchId, percorsoEntry
        );
    }

    /**
     * La risposta batch contiene i campi operativi necessari alla revisione rapida.
     * I blocchi XML completi restano persistiti e sono recuperabili dalla coda;
     * non vengono duplicati 50 volte nella risposta HTTP dell'acquisizione.
     */
    private ImportazionePreview previewCompatta(ImportazionePreview preview) {
        java.util.Map<String, Object> campi = new java.util.LinkedHashMap<>(preview.campiDocumento());
        campi.remove("xmlCompleto");
        campi.remove("datiGeneraliCompleti");
        campi.remove("datiBeniServiziCompleti");
        campi.remove("datiPagamentoCompleti");
        campi.remove("datiTrasmissione");
        campi.remove("datiTerzoIntermediario");
        return new ImportazionePreview(
            preview.formato(), preview.metodoEstrazione(), preview.tipoSuggerito(),
            campi, preview.cedentePrestatore(), preview.cessionarioCommittente(),
            preview.righe(), preview.riepiloghiIva(), preview.pagamenti(),
            preview.veicolo(), preview.testoEstratto(), preview.avvisi()
        );
    }

    private String sha256(MultipartFile file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[32 * 1024];
            try (InputStream input = file.getInputStream()) {
                int letti;
                while ((letti = input.read(buffer)) != -1) digest.update(buffer, 0, letti);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 non disponibile", e);
        }
    }

    private String nomeSicuro(String nome) {
        if (nome == null || nome.isBlank()) return "documento";
        String sicuro = nome.replaceAll("[\\\\/\\p{Cntrl}]", "_");
        return sicuro.length() > 255 ? sicuro.substring(sicuro.length() - 255) : sicuro;
    }

    private static final class FileMemoriaMultipartFile implements MultipartFile {
        private final String nome;
        private final String tipo;
        private final byte[] contenuto;

        private FileMemoriaMultipartFile(String nome, String tipo, byte[] contenuto) {
            this.nome = nome;
            this.tipo = tipo == null ? "application/octet-stream" : tipo;
            this.contenuto = contenuto;
        }

        @Override public String getName() { return "file"; }
        @Override public String getOriginalFilename() { return nome; }
        @Override public String getContentType() { return tipo; }
        @Override public boolean isEmpty() { return contenuto.length == 0; }
        @Override public long getSize() { return contenuto.length; }
        @Override public byte[] getBytes() { return contenuto; }
        @Override public InputStream getInputStream() { return new java.io.ByteArrayInputStream(contenuto); }
        @Override public void transferTo(File dest) throws IOException { Files.write(dest.toPath(), contenuto); }
    }

    private String utenteCorrente() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String name = authentication == null ? null : authentication.getName();
        return name == null || name.isBlank() ? "utente-non-identificato"
            : name.substring(0, Math.min(150, name.length()));
    }


}
