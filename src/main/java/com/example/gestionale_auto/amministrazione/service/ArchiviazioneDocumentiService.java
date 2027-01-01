package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.*;
import com.example.gestionale_auto.amministrazione.model.*;
import com.example.gestionale_auto.amministrazione.repository.*;
import com.example.gestionale_auto.contabilita.model.*;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

@Service
@RequiredArgsConstructor
public class ArchiviazioneDocumentiService {
    private final DocumentoAmministrativoRepository documenti;
    private final ImportazioneDocumentaleRepository importazioni;
    private final AllegatoAmministrativoRepository allegati;
    private final RegistrazioneIvaRepository registrazioni;
    private final OperazioneMargineIvaRepository margine;
    private final PrimaNotaRepository primeNote;
    private final ObjectMapper mapper;
    private final PlatformTransactionManager transactionManager;

    @Transactional(readOnly = true)
    public ArchiviazioneDocumentiPreviewResponse anteprima(ArchiviazioneDocumentiPreviewRequest request) {
        List<Long> ids = validaIds(request == null ? null : request.documentoIds());
        Set<Long> selezione = new HashSet<>(ids);
        List<ArchiviazioneDocumentiPreviewResponse.Elemento> elementi = new ArrayList<>();
        BigDecimal totale = BigDecimal.ZERO;
        int archiviabili = 0;
        Map<Long, Integer> selezionatiPerAnagrafica = new HashMap<>();

        for (Long id : ids) {
            DocumentoAmministrativo documento = documenti.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento non trovato: " + id));
            if (documento.getAnagrafica() != null) selezionatiPerAnagrafica.merge(documento.getAnagrafica().getId(), 1, Integer::sum);
            Valutazione v = valuta(documento, request.batchId());
            elementi.add(v.elemento());
            if (v.elemento().blocchi().isEmpty()) {
                archiviabili++;
                if (documento.getTotale() != null) totale = totale.add(documento.getTotale());
            }
        }

        List<ArchiviazioneDocumentiPreviewResponse.UsoAnagrafica> anagrafiche = new ArrayList<>();
        for (Long anagraficaId : selezionatiPerAnagrafica.keySet()) {
            long attivi = documenti.countByAnagraficaIdAndStatoNot(anagraficaId, DocumentoAmministrativo.Stato.ARCHIVIATO);
            long fuoriSelezione = Math.max(0, attivi - selezionatiPerAnagrafica.get(anagraficaId));
            anagrafiche.add(new ArchiviazioneDocumentiPreviewResponse.UsoAnagrafica(
                anagraficaId, (int) fuoriSelezione,
                fuoriSelezione > 0 ? "UTILIZZATA_DA_ALTRI_DOCUMENTI" : "POSSIBILE_ORFANA_NON_VERIFICATA_ALTRI_COLLEGAMENTI"
            ));
        }
        elementi.sort(Comparator.comparing(ArchiviazioneDocumentiPreviewResponse.Elemento::documentoId));
        String token = token(elementi, request.batchId());
        return new ArchiviazioneDocumentiPreviewResponse(token, ids.size(), archiviabili,
            ids.size() - archiviabili, totale, elementi, anagrafiche);
    }

    public ArchiviazioneDocumentiEsito esegui(ArchiviazioneDocumentiExecuteRequest request) {
        if (request == null || request.motivo() == null || request.motivo().isBlank()
                || request.operazioneId() == null || request.operazioneId().isBlank()
                || request.previewToken() == null || request.previewToken().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Anteprima, motivo e identificativo operazione sono obbligatori.");
        }
        List<Long> ids = validaIds(request.documentoIds());
        if (ids.size() >= 10 && !("ARCHIVIA " + ids.size() + " DOCUMENTI").equals(request.conferma())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Per un batch inserire la frase di conferma esatta: ARCHIVIA " + ids.size() + " DOCUMENTI.");
        }
        ArchiviazioneDocumentiPreviewResponse corrente = anteprima(
            new ArchiviazioneDocumentiPreviewRequest(ids, request.batchId()));
        if (!MessageDigest.isEqual(corrente.previewToken().getBytes(StandardCharsets.UTF_8),
                request.previewToken().getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Anteprima scaduta: documenti o collegamenti sono cambiati. Ricalcolare l'anteprima prima di procedere.");
        }

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        List<ArchiviazioneDocumentiEsito.Elemento> esiti = new ArrayList<>();
        int archiviati = 0, giaArchiviati = 0, bloccati = 0, errori = 0;
        Map<Long, ArchiviazioneDocumentiPreviewResponse.Elemento> byId = new HashMap<>();
        corrente.elementi().forEach(e -> byId.put(e.documentoId(), e));

        for (Long id : ids) {
            var preview = byId.get(id);
            if (preview == null) {
                bloccati++;
                esiti.add(new ArchiviazioneDocumentiEsito.Elemento(id, "BLOCCATO", "Documento non presente nell'anteprima."));
                continue;
            }
            if (!preview.blocchi().isEmpty()
                    && !preview.blocchi().contains("Documento già archiviato.")) {
                bloccati++;
                esiti.add(new ArchiviazioneDocumentiEsito.Elemento(id, "BLOCCATO", String.join(" ", preview.blocchi())));
                continue;
            }
            try {
                String esito = tx.execute(status -> archiviaUno(id, preview.fingerprint(),
                    request.operazioneId(), request.batchId(), request.motivo()));
                if ("ARCHIVIATO".equals(esito)) archiviati++;
                else if ("GIA_ARCHIVIATO".equals(esito)) giaArchiviati++;
                else bloccati++;
                esiti.add(new ArchiviazioneDocumentiEsito.Elemento(id, esito, messaggioEsito(esito)));
            } catch (RuntimeException e) {
                errori++;
                esiti.add(new ArchiviazioneDocumentiEsito.Elemento(id, "ERRORE",
                    e instanceof ResponseStatusException r && r.getReason() != null
                        ? r.getReason() : "Errore durante l'archiviazione del singolo documento; verificare audit e riprovare."));
            }
        }
        return new ArchiviazioneDocumentiEsito(request.operazioneId(), ids.size(), archiviati,
            giaArchiviati, bloccati, errori, Instant.now(), esiti);
    }

    @Transactional
    public Map<String, Object> ripristina(Long id, RipristinoDocumentoRequest request) {
        if (request == null || request.motivo() == null || request.motivo().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Indicare il motivo del ripristino.");
        }
        DocumentoAmministrativo documento = documenti.findByIdForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento non trovato."));
        if (documento.getStato() != DocumentoAmministrativo.Stato.ARCHIVIATO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Il documento non è archiviato.");
        }
        ObjectNode root = leggiSnapshot(documento);
        JsonNode archivio = root.path("archiviazioneDocumento");
        String statoPrima = archivio.path("statoPrima").asText("");
        if (!"BOZZA".equals(statoPrima) && !"REGISTRATO".equals(statoPrima)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Stato precedente non recuperabile: ripristino bloccato.");
        }
        for (ImportazioneDocumentale item : importazioni.findAllByDocumentoId(id)) {
            if (item.getSha256() != null) {
                for (ImportazioneDocumentale altro : importazioni.findAllBySha256(item.getSha256())) {
                    if (altro.getDocumentoId() != null && !altro.getDocumentoId().equals(id)
                            && altro.getStato() == ImportazioneDocumentale.Stato.REGISTRATA) {
                        DocumentoAmministrativo attivo = documenti.findById(altro.getDocumentoId()).orElse(null);
                        if (attivo != null && attivo.getStato() != DocumentoAmministrativo.Stato.ARCHIVIATO) {
                            throw new ResponseStatusException(HttpStatus.CONFLICT,
                                "Esiste già un documento attivo con lo stesso hash: ripristino impedito per evitare duplicati.");
                        }
                    }
                    if (!Objects.equals(altro.getId(), item.getId())
                            && altro.getStato() == ImportazioneDocumentale.Stato.DA_REVISIONARE) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Esiste una nuova importazione in coda con lo stesso hash: completarla o archiviarla prima del ripristino.");
                    }
                }
            }
        }
        verificaCollegamentiAttivi(id, root);
        DocumentoAmministrativo.Stato precedente = DocumentoAmministrativo.Stato.valueOf(statoPrima);
        ObjectNode event = mapper.createObjectNode();
        event.put("azione", "RIPRISTINO");
        event.put("utente", utenteCorrente());
        event.put("data", Instant.now().toString());
        event.put("motivo", request.motivo());
        event.put("statoPrima", "ARCHIVIATO");
        event.put("statoDopo", precedente.name());
        root.withArray("auditArchiviazioneDocumenti").add(event);
        root.with("archiviazioneDocumento").put("ripristinato", true);
        documento.setDatiEstratti(scrivi(root));
        documento.setStato(precedente);
        documenti.save(documento);
        for (ImportazioneDocumentale item : importazioni.findAllByDocumentoId(id)) {
            item.setStato(ImportazioneDocumentale.Stato.REGISTRATA);
            importazioni.save(item);
        }
        return Map.of("documentoId", id, "stato", precedente.name(), "ripristinato", true, "audit", event);
    }


    @Transactional(readOnly = true)
    public ArchiviazioneCodaPreviewResponse anteprimaCoda(ArchiviazioneCodaPreviewRequest request) {
        List<Long> ids = validaIds(request == null ? null : request.importazioneIds());
        List<ArchiviazioneCodaPreviewResponse.Elemento> elementi = new ArrayList<>();
        int archiviabili = 0;
        for (Long id : ids) {
            ImportazioneDocumentale item = importazioni.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Elemento coda non trovato: " + id));
            List<String> blocchi = new ArrayList<>();
            String[] metadata = metadataCoda(item);
            String origine = metadata[0].isBlank() ? "ORIGINE_STORICA_NON_CLASSIFICATA" : metadata[0];
            if (item.getDocumentoId() != null) blocchi.add("Elemento collegato a un documento: usare l'archiviazione documentale, non la pulizia coda.");
            if (item.getStato() != ImportazioneDocumentale.Stato.ERRORE
                    && item.getStato() != ImportazioneDocumentale.Stato.IGNORATA
                    && item.getStato() != ImportazioneDocumentale.Stato.ARCHIVIATA) {
                blocchi.add("Sono archiviabili separatamente solo elementi ERRORE o IGNORATA senza documento collegato.");
            }
            if (item.getStato() == ImportazioneDocumentale.Stato.ARCHIVIATA) blocchi.add("Elemento coda già archiviato.");
            if (request.batchId() != null && !request.batchId().isBlank()
                    && !request.batchId().equals(metadata[1])) blocchi.add("Elemento non appartenente al batch selezionato.");
            String fingerprint = fingerprintCoda(item);
            elementi.add(new ArchiviazioneCodaPreviewResponse.Elemento(item.getId(), item.getNomeOriginale(),
                item.getStato().name(), origine, metadata[1], item.getSha256(), item.getDocumentoId(),
                List.copyOf(blocchi), fingerprint));
            if (blocchi.isEmpty()) archiviabili++;
        }
        elementi.sort(Comparator.comparing(ArchiviazioneCodaPreviewResponse.Elemento::importazioneId));
        return new ArchiviazioneCodaPreviewResponse(tokenCoda(elementi, request.batchId()),
            ids.size(), archiviabili, ids.size() - archiviabili, elementi);
    }

    public ArchiviazioneCodaEsito archiviaCoda(ArchiviazioneCodaExecuteRequest request) {
        if (request == null || request.motivo() == null || request.motivo().isBlank()
                || request.operazioneId() == null || request.operazioneId().isBlank()
                || request.previewToken() == null || request.previewToken().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Anteprima, motivo e identificativo operazione sono obbligatori.");
        }
        List<Long> ids = validaIds(request.importazioneIds());
        if (ids.size() >= 10 && !("ARCHIVIA " + ids.size() + " ELEMENTI CODA").equals(request.conferma())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Per un batch inserire la frase di conferma esatta: ARCHIVIA " + ids.size() + " ELEMENTI CODA.");
        }
        var preview = anteprimaCoda(new ArchiviazioneCodaPreviewRequest(ids, request.batchId()));
        if (!MessageDigest.isEqual(preview.previewToken().getBytes(StandardCharsets.UTF_8),
                request.previewToken().getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Anteprima coda scaduta: ricalcolare prima di archiviare.");
        }
        Map<Long, ArchiviazioneCodaPreviewResponse.Elemento> byId = new HashMap<>();
        preview.elementi().forEach(e -> byId.put(e.importazioneId(), e));
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        List<ArchiviazioneCodaEsito.Elemento> esiti = new ArrayList<>();
        int archiviati = 0, bloccati = 0, errori = 0;
        for (Long id : ids) {
            var e = byId.get(id);
            if (e == null || (!e.blocchi().isEmpty()
                    && !e.blocchi().contains("Elemento coda già archiviato."))) {
                bloccati++;
                esiti.add(new ArchiviazioneCodaEsito.Elemento(id, "BLOCCATO",
                    e == null ? "Elemento assente nell'anteprima." : String.join(" ", e.blocchi())));
                continue;
            }
            try {
                String stato = tx.execute(status -> archiviaCodaUno(id, e.fingerprint(),
                    request.operazioneId(), request.batchId(), request.motivo()));
                if ("ARCHIVIATA".equals(stato) || "GIA_ARCHIVIATA".equals(stato)) archiviati++;
                else bloccati++;
                esiti.add(new ArchiviazioneCodaEsito.Elemento(id, stato, stato.equals("ARCHIVIATA")
                    ? "Elemento coda archiviato logicamente; errore e file conservati." : "Elemento già archiviato dalla stessa operazione."));
            } catch (RuntimeException ex) {
                errori++;
                esiti.add(new ArchiviazioneCodaEsito.Elemento(id, "ERRORE",
                    ex instanceof ResponseStatusException r && r.getReason() != null ? r.getReason() : "Errore durante l'archiviazione dell'elemento coda."));
            }
        }
        return new ArchiviazioneCodaEsito(request.operazioneId(), ids.size(), archiviati, bloccati, errori, Instant.now(), esiti);
    }

    private String archiviaCodaUno(Long id, String fingerprintAtteso, String operazioneId, String batchId, String motivo) {
        ImportazioneDocumentale item = importazioni.findByIdForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Elemento coda non trovato."));
        ObjectNode root = snapshotCoda(item);
        if (root.has("campiDocumento")) {
            ObjectNode wrapper = mapper.createObjectNode();
            wrapper.set("_vectoOriginalPreview", root.deepCopy());
            root = wrapper;
        }
        if (item.getStato() == ImportazioneDocumentale.Stato.ARCHIVIATA) {
            if (operazioneId.equals(root.path("_vectoQueueArchive").path("operazioneId").asText())) return "GIA_ARCHIVIATA";
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Elemento coda già archiviato da un'altra operazione.");
        }
        if (item.getDocumentoId() != null || (item.getStato() != ImportazioneDocumentale.Stato.ERRORE
                && item.getStato() != ImportazioneDocumentale.Stato.IGNORATA)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Elemento non più archiviabile come errore/metadato.");
        }
        if (!fingerprintAtteso.equals(fingerprintCoda(item))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Elemento coda modificato dopo l'anteprima.");
        }
        ObjectNode audit = root.putObject("_vectoQueueArchive");
        audit.put("operazioneId", operazioneId);
        if (batchId != null) audit.put("batchId", batchId);
        audit.put("utente", utenteCorrente());
        audit.put("data", Instant.now().toString());
        audit.put("motivo", motivo);
        audit.put("statoPrima", item.getStato().name());
        audit.put("statoDopo", ImportazioneDocumentale.Stato.ARCHIVIATA.name());
        item.setAnteprimaJson(scrivi(root));
        item.setStato(ImportazioneDocumentale.Stato.ARCHIVIATA);
        importazioni.save(item);
        // Il file temporaneo, se presente, non viene cancellato senza una policy di retention.
        return "ARCHIVIATA";
    }

    private ObjectNode snapshotCoda(ImportazioneDocumentale item) {
        try {
            JsonNode root = item.getAnteprimaJson() == null || item.getAnteprimaJson().isBlank()
                ? mapper.createObjectNode() : mapper.readTree(item.getAnteprimaJson());
            if (root instanceof ObjectNode object) return object;
            return mapper.createObjectNode();
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Metadati coda non leggibili.", e);
        }
    }

    private String fingerprintCoda(ImportazioneDocumentale item) {
        return sha(item.getId() + "|" + item.getStato() + "|" + item.getDocumentoId() + "|"
            + item.getSha256() + "|" + item.getPercorsoStorage() + "|" + item.getErrore() + "|"
            + sha(item.getAnteprimaJson()));
    }

    private String tokenCoda(List<ArchiviazioneCodaPreviewResponse.Elemento> elementi, String batchId) {
        StringBuilder raw = new StringBuilder("VECTO-QUEUE-ARCHIVE-v1|").append(batchId == null ? "" : batchId);
        elementi.forEach(e -> raw.append('|').append(e.importazioneId()).append(':').append(e.fingerprint()));
        return sha(raw.toString());
    }

    private String archiviaUno(Long id, String fingerprintAtteso, String operazioneId, String batchId, String motivo) {
        DocumentoAmministrativo documento = documenti.findByIdForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento non trovato."));
        ObjectNode root = leggiSnapshot(documento);
        if (documento.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO) {
            if (contieneOperazione(root, operazioneId)) return "GIA_ARCHIVIATO";
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Documento già archiviato da un'altra operazione.");
        }
        Valutazione corrente = valuta(documento, batchId);
        if (!corrente.elemento().blocchi().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, String.join(" ", corrente.elemento().blocchi()));
        }
        if (!fingerprintAtteso.equals(corrente.elemento().fingerprint())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Documento o collegamenti modificati dopo l'anteprima.");
        }

        Instant now = Instant.now();
        ObjectNode evento = mapper.createObjectNode();
        evento.put("azione", "ARCHIVIAZIONE");
        evento.put("operazioneId", operazioneId);
        if (batchId != null) evento.put("batchId", batchId);
        evento.put("utente", utenteCorrente());
        evento.put("data", now.toString());
        evento.put("motivo", motivo);
        evento.put("statoPrima", documento.getStato().name());
        evento.put("statoDopo", DocumentoAmministrativo.Stato.ARCHIVIATO.name());
        evento.put("tipo", documento.getTipo().name());
        evento.put("numeroDocumento", documento.getNumeroDocumento());
        evento.put("dataDocumento", documento.getDataDocumento() == null ? null : documento.getDataDocumento().toString());
        evento.put("dataScadenza", documento.getDataScadenza() == null ? null : documento.getDataScadenza().toString());
        evento.put("anagraficaId", documento.getAnagrafica() == null ? null : documento.getAnagrafica().getId());
        evento.put("totale", documento.getTotale() == null ? null : documento.getTotale().toPlainString());
        evento.put("valuta", documento.getValuta());
        evento.put("hashXmlImportati", String.join(",", importazioni.findAllByDocumentoId(id).stream()
            .map(ImportazioneDocumentale::getSha256).filter(Objects::nonNull).distinct().sorted().toList()));
        evento.put("allegatiConservati", allegati.findAllByDocumentoIdOrderByCaricatoIlDesc(id).size());

        ObjectNode archivio = root.putObject("archiviazioneDocumento");
        archivio.put("operazioneId", operazioneId);
        if (batchId != null) archivio.put("batchId", batchId);
        archivio.put("statoPrima", documento.getStato().name());
        archivio.put("archiviatoIl", now.toString());
        archivio.put("archiviatoDa", utenteCorrente());
        archivio.put("motivo", motivo);
        archivio.put("ripristinato", false);
        root.withArray("auditArchiviazioneDocumenti").add(evento);
        documento.setDatiEstratti(scrivi(root));
        documento.setStato(DocumentoAmministrativo.Stato.ARCHIVIATO);
        documenti.save(documento);
        for (ImportazioneDocumentale item : importazioni.findAllByDocumentoId(id)) {
            item.setStato(ImportazioneDocumentale.Stato.ARCHIVIATA);
            importazioni.save(item);
        }
        // XML, PDF, allegati e file storage restano conservati secondo la retention esistente.
        return "ARCHIVIATO";
    }

    private Valutazione valuta(DocumentoAmministrativo documento, String batchId) {
        List<String> blocchi = new ArrayList<>();
        List<String> avvisi = new ArrayList<>();
        List<ImportazioneDocumentale> queue = importazioni.findAllByDocumentoId(documento.getId());
        List<AllegatoAmministrativo> files = allegati.findAllByDocumentoIdOrderByCaricatoIlDesc(documento.getId());
        List<RegistrazioneIva> iva = registrazioni.findByDocumentoId(documento.getId()).map(List::of).orElse(List.of());
        List<OperazioneMargineIva> margineDoc = margine.findAllByDocumentoId(documento.getId());
        List<PrimaNota> note = primeNote.findAllByDocumentoId(documento.getId());

        if (documento.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO) blocchi.add("Documento già archiviato.");
        if (isTest(documento)) blocchi.add("Documento TEST escluso dalla rimozione batch.");
        if (queue.isEmpty() && files.isEmpty()) {
            blocchi.add("Origine importazione non verificabile: per archiviare è necessario conservare almeno un allegato documentale o un collegamento di coda.");
        } else if (queue.isEmpty()) {
            avvisi.add("Documento senza elemento di coda: archiviazione consentita perché l'allegato originale è conservato; provenienza non verificabile automaticamente.");
        }
        if (queue.stream().anyMatch(q -> q.getStato() != ImportazioneDocumentale.Stato.REGISTRATA
                && q.getStato() != ImportazioneDocumentale.Stato.ARCHIVIATA
                && !(q.getStato() == ImportazioneDocumentale.Stato.DA_REVISIONARE
                    && Objects.equals(q.getDocumentoId(), documento.getId()) && !files.isEmpty()))) {
            blocchi.add("Stato coda non coerente con il documento collegato: completare o correggere il collegamento prima dell'archiviazione.");
        }

        String origine = "IMPORTAZIONE_STORICA_NON_CLASSIFICATA";
        Set<String> origini = new TreeSet<>();
        Set<String> batches = new TreeSet<>();
        boolean batchMancante = false;
        String percorsoEntry = null;
        for (ImportazioneDocumentale q : queue) {
            String[] metadata = metadataCoda(q);
            origini.add(metadata[0] == null || metadata[0].isBlank()
                ? "IMPORTAZIONE_STORICA_NON_CLASSIFICATA" : metadata[0]);
            if (metadata[1] != null && !metadata[1].isBlank()) batches.add(metadata[1]);
            else batchMancante = true;
            if (metadata.length > 2 && metadata[2] != null && !metadata[2].isBlank()) percorsoEntry = metadata[2];
        }
        if (origini.size() > 1) blocchi.add("Il documento ha provenienze di importazione miste: verificare manualmente prima di archiviare.");
        origine = origini.contains("ZIP") && origini.size() == 1 ? "ZIP" : "IMPORTAZIONE_STORICA_NON_CLASSIFICATA";
        String batchRilevato = batches.size() == 1 && !batchMancante ? batches.iterator().next() : null;
        if (batches.size() > 1 || (batchMancante && !batches.isEmpty())) {
            blocchi.add("Gli elementi di coda collegati riportano batch ZIP mancanti o discordanti: archiviazione batch bloccata.");
        }
        if ("IMPORTAZIONE_STORICA_NON_CLASSIFICATA".equals(origine)) {
            avvisi.add("Provenienza ZIP/batch non presente nei metadati storici: confrontare manualmente hash SHA-256 e nome/percorso entry con il manifest ZIP originale prima di confermare un batch.");
        }
        if (batchId != null && !batchId.isBlank()
                && (batchRilevato == null || !batchId.equals(batchRilevato))) {
            blocchi.add("Il documento non appartiene al batch ZIP selezionato.");
        }

        ObjectNode root;
        try {
            root = leggiSnapshot(documento);
        } catch (ResponseStatusException e) {
            blocchi.add("Snapshot dati estratti non leggibile: archiviazione bloccata.");
            root = mapper.createObjectNode();
        }
        String statoRevisione = root.path("revisioneIva").path("stato").asText("");
        // Lo snapshot conserva la conferma storica; lo stato della registrazione persistente
        // è la fonte autorevole per decidere se esiste ancora un vincolo IVA attivo.
        // Gli snapshot legacy CONFERMATA_STAGING restano archiviabili se la registrazione
        // collegata è già STORNATA/ANNULLATA.
        boolean registrazioneIvaTerminale = !iva.isEmpty() && iva.stream().allMatch(r ->
            r.getStato() == StatoRegistrazioneIva.STORNATA || r.getStato() == StatoRegistrazioneIva.ANNULLATA);
        if (statoRevisione.startsWith("CONFERMATA") && iva.isEmpty()) {
            blocchi.add("Revisione IVA confermata senza registrazione IVA collegata: verificare il flusso fiscale prima di archiviare.");
        }
        String statoAutomazione = root.path("automazioneContabile").path("stato").asText("");
        if (Set.of("CONTABILIZZATA", "IN_CORSO", "BOZZA_GENERATA").contains(statoAutomazione)) {
            blocchi.add("Automazione contabile attiva o già contabilizzata: verificare e annullare/stornare tramite il flusso contabile, senza cancellazioni a cascata.");
        }
        if (!iva.isEmpty() && iva.stream().anyMatch(r -> r.getStato() != StatoRegistrazioneIva.STORNATA && r.getStato() != StatoRegistrazioneIva.ANNULLATA)) {
            blocchi.add("Esiste una registrazione IVA non stornata: annullarla/stornarla con motivazione prima di archiviare.");
        } else if (!iva.isEmpty()) avvisi.add("Sono presenti registrazioni IVA annullate/stornate: rimangono conservate nello storico.");
        if (margineDoc.stream().anyMatch(r -> r.getStato() != StatoOperazioneMargineIva.STORNATA)) {
            blocchi.add("Esiste un'operazione margine non stornata: stornarla con motivazione prima di archiviare.");
        } else if (!margineDoc.isEmpty()) avvisi.add("Sono presenti operazioni margine stornate: rimangono conservate nello storico.");
        if (note.stream().anyMatch(n -> n.getStato() == StatoPrimaNota.BOZZA || n.getStato() == StatoPrimaNota.CONTABILIZZATA)) {
            blocchi.add("Esiste una prima nota in bozza o contabilizzata: annullare/stornare con motivazione prima di archiviare.");
        } else if (!note.isEmpty()) avvisi.add("Sono presenti scritture annullate/stornate: rimangono conservate nello storico.");
        if (!files.isEmpty()) avvisi.add(files.size() + " allegati/XML/PDF saranno conservati; nessuna cancellazione fisica storage.");
        if (documento.getDataScadenza() != null) {
            avvisi.add("Scadenza documentale presente (" + documento.getDataScadenza()
                + "): non equivale a una partita o a un residuo certo. Il modello partite/pagamenti non è ancora attivo.");
        }

        List<Long> queueIds = queue.stream().map(ImportazioneDocumentale::getId).sorted().toList();
        List<String> hashes = queue.stream().map(ImportazioneDocumentale::getSha256).filter(Objects::nonNull).distinct().sorted().toList();
        List<ArchiviazioneDocumentiPreviewResponse.Collegamento> collegamenti = new ArrayList<>();
        collegamenti.add(new ArchiviazioneDocumentiPreviewResponse.Collegamento("SNAPSHOT_REVISIONE_IVA",
            statoRevisione.isBlank() ? "NON_PRESENTE" : statoRevisione, statoRevisione.isBlank() ? 0 : 1,
            statoRevisione.startsWith("CONFERMATA")
                ? (iva.isEmpty()
                    ? "Revisione IVA confermata senza registrazione collegata: verificare il flusso fiscale."
                    : registrazioneIvaTerminale
                        ? "Snapshot storico conservato; registrazione IVA terminale."
                        : "Registrazione IVA persistente attiva; archiviazione bloccata.")
                : "Snapshot storico conservato; vincoli valutati sulle registrazioni IVA persistenti."));
        collegamenti.add(new ArchiviazioneDocumentiPreviewResponse.Collegamento("REGISTRAZIONI_IVA",
            iva.isEmpty() ? "ASSENTE" : iva.stream().map(r -> r.getStato().name()).distinct().sorted().toList().toString(),
            iva.size(), iva.isEmpty() ? "Nessuna registrazione IVA collegata." : "Registrazioni ed eventi restano conservati."));
        collegamenti.add(new ArchiviazioneDocumentiPreviewResponse.Collegamento("OPERAZIONI_MARGINE",
            margineDoc.isEmpty() ? "ASSENTE" : margineDoc.stream().map(r -> r.getStato().name()).distinct().sorted().toList().toString(),
            margineDoc.size(), margineDoc.isEmpty() ? "Nessuna operazione margine collegata." : "Le operazioni margine non vengono cancellate."));
        collegamenti.add(new ArchiviazioneDocumentiPreviewResponse.Collegamento("PRIMA_NOTA",
            note.isEmpty() ? "ASSENTE" : note.stream().map(n -> n.getStato().name()).distinct().sorted().toList().toString(),
            note.size(), note.isEmpty() ? "Nessuna prima nota collegata." : "Le scritture e gli storni restano conservati."));
        collegamenti.add(new ArchiviazioneDocumentiPreviewResponse.Collegamento("SCADENZE_PARTITE",
            documento.getDataScadenza() == null ? "NESSUNA_SCADENZA_DOCUMENTALE" : "SOLO_SCADENZA_DOCUMENTALE",
            documento.getDataScadenza() == null ? 0 : 1,
            documento.getDataScadenza() == null ? "Nessuna data scadenza documentale."
                : "Data " + documento.getDataScadenza() + "; non esistono partite/pagamenti persistenti verificabili, residuo non determinabile."));
        collegamenti.add(new ArchiviazioneDocumentiPreviewResponse.Collegamento("ALLEGATI_STORAGE",
            files.isEmpty() ? "ASSENTE" : "CONSERVATO", files.size(),
            files.isEmpty() ? "Nessun allegato collegato." : "File e riferimenti storage conservati; nessuna cancellazione fisica."));
        collegamenti.add(new ArchiviazioneDocumentiPreviewResponse.Collegamento("CODA_IMPORTAZIONE",
            queue.isEmpty() ? "ASSENTE" : queue.stream().map(q -> q.getStato().name()).distinct().sorted().toList().toString(),
            queue.size(), queue.isEmpty() ? "Provenienza non verificabile." : "Gli elementi collegati vengono archiviati insieme al documento."));
        collegamenti.add(new ArchiviazioneDocumentiPreviewResponse.Collegamento("AUTOMAZIONE",
            statoAutomazione.isBlank() ? "NON_PRESENTE" : statoAutomazione, statoAutomazione.isBlank() ? 0 : 1,
            statoAutomazione.isBlank() ? "Nessun evento automazione nello snapshot." : "Stato automazione conservato nello snapshot."));
        String fingerprint = fingerprint(documento, queue, files, iva, margineDoc, note);
        var elemento = new ArchiviazioneDocumentiPreviewResponse.Elemento(
            documento.getId(), documento.getTipo().name(), documento.getNumeroDocumento(),
            documento.getDataDocumento(), documento.getTotale(), documento.getValuta(),
            documento.getStato().name(), origine, batchRilevato, percorsoEntry, queueIds, hashes, files.size(),
            List.copyOf(collegamenti), List.copyOf(blocchi), List.copyOf(avvisi), fingerprint);
        return new Valutazione(elemento);
    }

    private void verificaCollegamentiAttivi(Long id, ObjectNode root) {
        Optional<RegistrazioneIva> registrazioneIva = registrazioni.findByDocumentoId(id);
        boolean registrazioneIvaTerminale = registrazioneIva.map(r ->
            r.getStato() == StatoRegistrazioneIva.STORNATA || r.getStato() == StatoRegistrazioneIva.ANNULLATA).orElse(false);
        if (root.path("revisioneIva").path("stato").asText("").startsWith("CONFERMATA")
                && !registrazioneIvaTerminale) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Revisione IVA confermata senza registrazione terminale: ripristino non sicuro.");
        }
        if (registrazioneIva.filter(r -> r.getStato() != StatoRegistrazioneIva.STORNATA
                    && r.getStato() != StatoRegistrazioneIva.ANNULLATA).isPresent()
                || margine.findAllByDocumentoId(id).stream().anyMatch(r -> r.getStato() != StatoOperazioneMargineIva.STORNATA)
                || primeNote.findAllByDocumentoId(id).stream().anyMatch(n -> n.getStato() == StatoPrimaNota.BOZZA || n.getStato() == StatoPrimaNota.CONTABILIZZATA)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Sono presenti collegamenti IVA/contabili attivi: ripristino bloccato.");
        }
    }

    private ObjectNode leggiSnapshot(DocumentoAmministrativo documento) {
        try {
            JsonNode root = documento.getDatiEstratti() == null || documento.getDatiEstratti().isBlank()
                ? mapper.createObjectNode() : mapper.readTree(documento.getDatiEstratti());
            return root instanceof ObjectNode object ? object : mapper.createObjectNode();
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Snapshot JSON del documento non leggibile.", e);
        }
    }

    private String scrivi(ObjectNode root) {
        try { return mapper.writeValueAsString(root); }
        catch (Exception e) { throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Impossibile aggiornare audit documento.", e); }
    }

    private boolean contieneOperazione(ObjectNode root, String operationId) {
        JsonNode events = root.path("auditArchiviazioneDocumenti");
        if (!events.isArray()) return false;
        for (JsonNode event : events) if ("ARCHIVIAZIONE".equals(event.path("azione").asText())
                && operationId.equals(event.path("operazioneId").asText())) return true;
        return false;
    }

    private String[] metadataCoda(ImportazioneDocumentale q) {
        try {
            JsonNode root = q.getAnteprimaJson() == null ? mapper.createObjectNode() : mapper.readTree(q.getAnteprimaJson());
            JsonNode campi = root.path("campiDocumento");
            if (campi.isMissingNode()) campi = root.path("_vectoOriginalPreview").path("campiDocumento");
            JsonNode meta = root.path("_vectoMetadata");
            String origine = campi.path("_vectoOrigine").asText(meta.path("origine").asText(""));
            String batch = campi.path("_vectoBatchId").asText(meta.path("batchId").asText(null));
            String entry = campi.path("_vectoPercorsoEntry").asText(meta.path("percorsoEntry").asText(null));
            return new String[]{origine, batch, entry};
        } catch (Exception e) { return new String[]{"", null, null}; }
    }

    private String fingerprint(DocumentoAmministrativo d, List<ImportazioneDocumentale> q,
            List<AllegatoAmministrativo> a, List<RegistrazioneIva> iva,
            List<OperazioneMargineIva> margineDoc, List<PrimaNota> note) {
        StringBuilder raw = new StringBuilder().append(d.getId()).append('|').append(d.getStato()).append('|')
            .append(d.getModificatoIl()).append('|').append(sha(d.getDatiEstratti()));
        q.stream().sorted(Comparator.comparing(ImportazioneDocumentale::getId)).forEach(x ->
            raw.append("|Q:").append(x.getId()).append(':').append(x.getStato()).append(':').append(x.getSha256()).append(':').append(x.getDocumentoId()));
        a.stream().sorted(Comparator.comparing(AllegatoAmministrativo::getId)).forEach(x ->
            raw.append("|A:").append(x.getId()).append(':').append(x.getSha256()));
        iva.forEach(x -> raw.append("|I:").append(x.getId()).append(':').append(x.getStato()));
        margineDoc.stream().sorted(Comparator.comparing(OperazioneMargineIva::getId)).forEach(x -> raw.append("|M:").append(x.getId()).append(':').append(x.getStato()));
        note.stream().sorted(Comparator.comparing(PrimaNota::getId)).forEach(x -> raw.append("|N:").append(x.getId()).append(':').append(x.getStato()));
        return sha(raw.toString());
    }

    private String token(List<ArchiviazioneDocumentiPreviewResponse.Elemento> elements, String batchId) {
        StringBuilder raw = new StringBuilder("VECTO-ARCHIVE-v1|").append(batchId == null ? "" : batchId);
        elements.forEach(e -> raw.append('|').append(e.documentoId()).append(':').append(e.fingerprint()));
        return sha(raw.toString());
    }

    private String sha(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(
            (value == null ? "" : value).getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException("SHA-256 non disponibile", e); }
    }

    private String hashAllegati(List<ImportazioneDocumentale> queue) {
        return queue.stream().map(ImportazioneDocumentale::getSha256).filter(Objects::nonNull).sorted().reduce((a,b)->a+","+b).orElse("");
    }

    private List<Long> validaIds(List<Long> input) {
        if (input == null || input.isEmpty() || input.size() > 100 || input.stream().anyMatch(Objects::isNull)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selezionare da 1 a 100 documenti.");
        }
        List<Long> ids = input.stream().distinct().sorted().toList();
        if (ids.size() != input.size()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La selezione contiene identificativi duplicati.");
        return ids;
    }

    private boolean isTest(DocumentoAmministrativo d) {
        String numero = Objects.toString(d.getNumeroDocumento(), "").trim().toUpperCase(Locale.ROOT);
        String descrizione = Objects.toString(d.getDescrizione(), "").trim().toUpperCase(Locale.ROOT);
        return numero.startsWith("TEST-") || descrizione.startsWith("TEST-");
    }

    private String utenteCorrente() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null || auth.getName() == null ? "utente-non-identificato" : auth.getName();
    }

    private String messaggioEsito(String esito) {
        return switch (esito) {
            case "ARCHIVIATO" -> "Archiviazione logica completata; allegati e audit conservati.";
            case "GIA_ARCHIVIATO" -> "Documento già archiviato dalla stessa operazione (retry idempotente).";
            default -> "Documento non archiviato.";
        };
    }

    private record Valutazione(ArchiviazioneDocumentiPreviewResponse.Elemento elemento) {}
}
