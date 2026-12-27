package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.contabilita.model.StatoPrimaNota;
import com.example.gestionale_auto.iva.model.StatoOperazioneMargineIva;
import com.example.gestionale_auto.iva.model.StatoRegistrazioneIva;
import com.example.gestionale_auto.iva.repository.OperazioneMargineIvaRepository;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class TestDocumentCleanupService {
    private final DocumentoAmministrativoRepository documenti;
    private final RegistrazioneIvaRepository registrazioni;
    private final OperazioneMargineIvaRepository operazioniMargine;
    private final PrimaNotaRepository primaNotaRepository;
    private final ObjectMapper mapper;

    @Transactional(readOnly = true)
    public Map<String, Object> anteprimaCleanup() {
        List<DocumentoAmministrativo> testDocs = documenti.findAll().stream()
            .filter(this::isTest).sorted(Comparator.comparing(DocumentoAmministrativo::getId)).toList();
        List<Long> ids = testDocs.stream().filter(d -> d.getStato() != DocumentoAmministrativo.Stato.ARCHIVIATO)
            .map(DocumentoAmministrativo::getId).toList();
        List<Long> archivedIds = testDocs.stream().filter(d -> d.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO)
            .map(DocumentoAmministrativo::getId).toList();
        List<com.example.gestionale_auto.iva.model.RegistrazioneIva> regs = ids.isEmpty()
            ? List.of() : registrazioni.findAllByDocumentoIdIn(ids);
        List<com.example.gestionale_auto.iva.model.OperazioneMargineIva> ops = ids.isEmpty()
            ? List.of() : operazioniMargine.findAllByDocumentoIdIn(ids);
        List<com.example.gestionale_auto.contabilita.model.PrimaNota> notes = ids.isEmpty()
            ? List.of() : primaNotaRepository.findAllByDocumentoIdIn(ids);
        Set<Long> blocked = new java.util.HashSet<>();
        regs.stream().filter(r -> r.getStato() != StatoRegistrazioneIva.ANNULLATA
            && r.getStato() != StatoRegistrazioneIva.STORNATA).forEach(r -> blocked.add(r.getDocumento().getId()));
        ops.stream().filter(o -> o.getStato() != StatoOperazioneMargineIva.STORNATA)
            .forEach(o -> blocked.add(o.getDocumento().getId()));
        notes.stream().filter(n -> n.getStato() == StatoPrimaNota.BOZZA
            || n.getStato() == StatoPrimaNota.CONTABILIZZATA).forEach(n -> blocked.add(n.getDocumento().getId()));
        List<Long> eleggibili = ids.stream().filter(id -> !blocked.contains(id)).toList();
        List<Long> bloccati = ids.stream().filter(blocked::contains).toList();
        Map<String, Object> conteggi = new LinkedHashMap<>();
        conteggi.put("documentiTestTotali", testDocs.size());
        conteggi.put("attivi", ids.size());
        conteggi.put("archiviati", archivedIds.size());
        conteggi.put("esclusi", bloccati.size());
        conteggi.put("daArchiviare", ids.size());
        conteggi.put("giaArchiviati", archivedIds.size());
        conteggi.put("eleggibili", eleggibili.size());
        conteggi.put("bloccati", bloccati.size());
        conteggi.put("registrazioniCollegate", regs.size());
        conteggi.put("registrazioniAttive", regs.stream().filter(r -> r.getStato() != StatoRegistrazioneIva.ANNULLATA
            && r.getStato() != StatoRegistrazioneIva.STORNATA).count());
        conteggi.put("operazioniMargineCollegate", ops.size());
        conteggi.put("operazioniMargineAttive", ops.stream().filter(o -> o.getStato() != StatoOperazioneMargineIva.STORNATA).count());
        conteggi.put("primeNoteCollegate", notes.size());
        conteggi.put("primeNoteAttive", notes.stream().filter(n -> n.getStato() == StatoPrimaNota.BOZZA
            || n.getStato() == StatoPrimaNota.CONTABILIZZATA).count());
        return Map.ofEntries(
            Map.entry("conteggi", conteggi), Map.entry("documentoIdsAttivi", ids),
            Map.entry("documentoIdsArchiviati", archivedIds), Map.entry("documentoIdsEleggibili", eleggibili),
            Map.entry("documentoIdsBloccati", bloccati), Map.entry("snapshotHash", hashCleanup(testDocs)),
            Map.entry("soloPrefissoTEST", true), Map.entry("eliminazioneFisica", false),
            Map.entry("operazione", "ARCHIVIAZIONE_REVERSIBILE"), Map.entry("nessunDatoRealeIncluso", true));
    }

    @Transactional
    public Map<String, Object> archiviaBatchTest(Map<String, Object> request) {
        String motivo = Objects.toString(request.get("motivo"), "").trim();
        if (motivo.isBlank()) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Motivo obbligatorio.");
        List<Long> ids = idsCleanup(request.get("documentoIds"));
        if (ids.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Nessun documento TEST eleggibile da archiviare.");
        String expectedHash = Objects.toString(request.get("snapshotHash"), "");
        // Lock ordinato dell'intero insieme TEST: la preview/hash viene ricalcolata sotto lock.
        List<Long> allTestIds = documenti.findAll().stream().filter(this::isTest)
            .map(DocumentoAmministrativo::getId).sorted().toList();
        for (Long testId : allTestIds) {
            documenti.findByIdForUpdate(testId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.CONFLICT, "Record TEST cambiato durante il cleanup."));
        }
        Map<String, Object> preview = anteprimaCleanup();
        @SuppressWarnings("unchecked")
        List<Long> expectedIds = (List<Long>) preview.get("documentoIdsEleggibili");
        if (!ids.equals(expectedIds) || !expectedHash.equals(preview.get("snapshotHash"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Anteprima cleanup scaduta o dati cambiati. Ricalcolare conteggi e hash.");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> counts = (Map<String, Object>) preview.get("conteggi");
        // I record bloccati restano intatti: il batch archivia esclusivamente gli ID eleggibili inclusi nell'hash.
        List<Map<String, Object>> results = new ArrayList<>();
        for (Long id : ids) results.add(archiviaDocumentoTest(id, motivo));
        Map<String, Object> after = anteprimaCleanup();
        return Map.of("archiviati", results.size(), "risultati", results,
            "conteggiPrima", counts, "conteggiDopo", after.get("conteggi"),
            "snapshotHashDopo", after.get("snapshotHash"), "eliminazioneFisica", false);
    }

    @Transactional
    public Map<String, Object> ripristinaDocumentoTest(Long id, String motivo) {
        if (motivo == null || motivo.isBlank()) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Motivo obbligatorio.");
        DocumentoAmministrativo d = documenti.findByIdForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento TEST non trovato."));
        if (!isTest(d) || d.getStato() != DocumentoAmministrativo.Stato.ARCHIVIATO)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ripristino consentito solo a un documento TEST archiviato.");
        try {
            ObjectNode root = (ObjectNode) mapper.readTree(d.getDatiEstratti());
            ArrayNode events = root.withArray("auditArchiviazioneTest");
            String previous = null;
            for (int i = events.size() - 1; i >= 0; i--) {
                JsonNode e = events.get(i);
                if ("ARCHIVIAZIONE_TEST".equals(e.path("azione").asText())) {
                    previous = e.path("statoPrima").asText("BOZZA");
                    break;
                }
            }
            if (previous == null) throw new ResponseStatusException(HttpStatus.CONFLICT, "Storico archiviazione TEST non disponibile.");
            DocumentoAmministrativo.Stato restore;
            try { restore = DocumentoAmministrativo.Stato.valueOf(previous); }
            catch (Exception e) { throw new ResponseStatusException(HttpStatus.CONFLICT, "Stato precedente non valido."); }
            d.setStato(restore);
            ObjectNode event = mapper.createObjectNode();
            event.put("utente", utenteCorrente()); event.put("data", Instant.now().toString());
            event.put("azione", "RIPRISTINO_TEST"); event.put("statoPrima", "ARCHIVIATO");
            event.put("statoDopo", restore.name()); event.put("motivo", motivo);
            events.add(event);
            d.setDatiEstratti(mapper.writeValueAsString(root));
            documenti.save(d);
            return Map.of("documentoId", id, "stato", restore.name(), "ripristinato", true, "audit", event);
        } catch (JsonProcessingException e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Snapshot TEST non leggibile.", e);
        }
    }

    private boolean isTest(DocumentoAmministrativo d) {
        String numero = Objects.toString(d.getNumeroDocumento(), "").trim().toUpperCase();
        String descrizione = Objects.toString(d.getDescrizione(), "").trim().toUpperCase();
        return numero.startsWith("TEST-") || descrizione.startsWith("TEST-");
    }

    private List<Long> idsCleanup(Object value) {
        if (!(value instanceof List<?> list)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "documentoIds non validi.");
        try {
            List<Long> result = list.stream().map(v -> Long.valueOf(v.toString())).toList();
            if (new java.util.HashSet<>(result).size() != result.size())
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "documentoIds duplicati.");
            return result;
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "documentoIds devono essere interi validi.", e);
        }
    }

    private String hashCleanup(List<DocumentoAmministrativo> docs) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (DocumentoAmministrativo d : docs) {
                digest.update((d.getId() + "|" + d.getStato() + "|" + d.getModificatoIl() + "|"
                    + Objects.toString(d.getDatiEstratti(), "") + "\\n").getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception e) { throw new IllegalStateException("Hash cleanup TEST non calcolabile.", e); }
    }

    @Transactional
    public Map<String, Object> archiviaDocumentoTest(Long id, String motivo) {
        if (motivo == null || motivo.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Indicare il motivo dell'archiviazione.");
        }
        DocumentoAmministrativo documento = documenti.findByIdForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento non trovato."));
        String numero = Optional.ofNullable(documento.getNumeroDocumento()).orElse("").trim().toUpperCase();
        String descrizione = Optional.ofNullable(documento.getDescrizione()).orElse("").trim().toUpperCase();
        if (!numero.startsWith("TEST-") && !descrizione.startsWith("TEST-")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Archiviazione riservata a documenti esplicitamente etichettati TEST- nel numero o nella descrizione.");
        }
        if (documento.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO) {
            return Map.of("documentoId", id, "stato", "ARCHIVIATO", "giaArchiviato", true);
        }
        if (registrazioni.existsByDocumentoIdAndStatoNotIn(id, Set.of(StatoRegistrazioneIva.STORNATA, StatoRegistrazioneIva.ANNULLATA))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Documento TEST collegato a una registrazione IVA attiva: annulla prima la registrazione con motivazione.");
        }
        if (operazioniMargine.existsByDocumentoIdAndStatoNot(id, StatoOperazioneMargineIva.STORNATA)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Documento TEST collegato a un'operazione margine attiva: storna prima l'operazione con motivazione.");
        }
        if (primaNotaRepository.existsByDocumentoIdAndStatoIn(id,
                Set.of(StatoPrimaNota.BOZZA, StatoPrimaNota.CONTABILIZZATA))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Documento TEST collegato a una scrittura contabile attiva: annulla o storna prima la prima nota con motivazione.");
        }
        try {
            JsonNode existing = documento.getDatiEstratti() == null || documento.getDatiEstratti().isBlank()
                ? mapper.createObjectNode() : mapper.readTree(documento.getDatiEstratti());
            ObjectNode snapshot = existing instanceof ObjectNode objectNode ? objectNode : mapper.createObjectNode();
            ArrayNode audit = snapshot.withArray("auditArchiviazioneTest");
            ObjectNode event = mapper.createObjectNode();
            event.put("utente", utenteCorrente());
            event.put("data", Instant.now().toString());
            event.put("azione", "ARCHIVIAZIONE_TEST");
            event.put("statoPrima", documento.getStato().name());
            event.put("statoDopo", DocumentoAmministrativo.Stato.ARCHIVIATO.name());
            event.put("motivo", motivo.length() > 1000 ? motivo.substring(0, 1000) : motivo);
            audit.add(event);
            documento.setDatiEstratti(mapper.writeValueAsString(snapshot));
            documento.setStato(DocumentoAmministrativo.Stato.ARCHIVIATO);
            documenti.save(documento);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("documentoId", id);
            result.put("stato", "ARCHIVIATO");
            result.put("eliminato", false);
            result.put("audit", event);
            return result;
        } catch (JsonProcessingException e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Snapshot del documento non leggibile: archiviazione annullata.", e);
        }
    }

    private String utenteCorrente() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null || authentication.getName() == null ? "utente-non-identificato" : authentication.getName();
    }
}
