package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ImportazioneConfermaRequest;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.dto.PropostaContabileAutomaticaResponse;
import com.example.gestionale_auto.contabilita.service.PropostaContabileService;
import com.example.gestionale_auto.contabilita.service.ContabilitaService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;

/**
 * Completa l'importazione documentale con il tentativo automatico di generazione
 * della prima nota. L'archiviazione del documento non viene annullata se manca
 * una regola contabile o se i controlli rilevano un'eccezione.
 */
@Service
@RequiredArgsConstructor
public class ImportazioneAutomaticaService {
    private final ImportazioneDocumentoService importazione;
    private final PropostaContabileService proposte;
    private final ContabilitaService contabilita;
    private final DocumentoAmministrativoRepository documenti;
    private final ObjectMapper objectMapper;

    public DocumentoAmministrativo conferma(ImportazioneConfermaRequest request) {
        DocumentoAmministrativo documento = importazione.conferma(request);
        automatizzaContabilita(documento);
        return documento;
    }

    public DocumentoAmministrativo conferma(MultipartFile file, ImportazioneConfermaRequest request) throws IOException {
        DocumentoAmministrativo documento = importazione.conferma(file, request);
        automatizzaContabilita(documento);
        return documento;
    }

    private void automatizzaContabilita(DocumentoAmministrativo documento) {
        ObjectNode snapshot = snapshot(documento.getDatiEstratti());
        ObjectNode esito = objectMapper.createObjectNode();
        try {
            PropostaContabileAutomaticaResponse proposta = proposte.generaBozzaAutomatica(documento.getId());
            esito.put("causaleId", proposta.causaleId());
            esito.put("codiceCausale", proposta.codiceCausale());
            esito.put("versioneCausale", proposta.versioneCausale());
            esito.put("confidenzaAbbinamento", proposta.confidenzaAbbinamento());
            esito.put("motivazioneAbbinamento", proposta.motivazioneAbbinamento());
            esito.put("primaNotaId", proposta.proposta().id());
            esito.put("autocontabilizzazioneRichiesta", proposta.autocontabilizza());
            if (proposta.autocontabilizza()) {
                // La proposta è già stata salvata nella propria transazione: se la contabilizzazione
                // fallisce, la bozza resta disponibile per la revisione manuale.
                contabilita.contabilizza(proposta.proposta().id());
                esito.put("stato", "CONTABILIZZATA");
                esito.put("autocontabilizzata", true);
            } else {
                esito.put("stato", "BOZZA_GENERATA");
                esito.put("autocontabilizzata", false);
            }
        } catch (ResponseStatusException e) {
            esito.put("stato", "DA_VERIFICARE");
            esito.put("motivazione", e.getReason() == null ? e.getMessage() : e.getReason());
        }
        snapshot.set("automazioneContabile", esito);
        try {
            documento.setDatiEstratti(objectMapper.writeValueAsString(snapshot));
        } catch (Exception e) {
            throw new IllegalStateException("Impossibile salvare l'esito dell'automazione contabile.", e);
        }
        documenti.save(documento);
    }

    private ObjectNode snapshot(String datiEstratti) {
        if (datiEstratti != null && !datiEstratti.isBlank()) {
            try {
                JsonNode root = objectMapper.readTree(datiEstratti);
                if (root instanceof ObjectNode objectNode) return objectNode;
            } catch (Exception ignored) {
                // Il documento resta acquisito: l'esito viene conservato in uno snapshot separato.
            }
        }
        ObjectNode root = objectMapper.createObjectNode();
        if (datiEstratti != null && !datiEstratti.isBlank()) root.put("datiEstrattiOriginaliNonJson", datiEstratti);
        return root;
    }
}
