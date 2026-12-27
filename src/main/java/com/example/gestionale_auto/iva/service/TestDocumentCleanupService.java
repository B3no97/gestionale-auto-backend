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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class TestDocumentCleanupService {
    private final DocumentoAmministrativoRepository documenti;
    private final RegistrazioneIvaRepository registrazioni;
    private final OperazioneMargineIvaRepository operazioniMargine;
    private final PrimaNotaRepository primaNotaRepository;
    private final ObjectMapper mapper;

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
