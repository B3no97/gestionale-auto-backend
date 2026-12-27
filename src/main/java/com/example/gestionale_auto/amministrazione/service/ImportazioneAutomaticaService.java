package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ImportazioneConfermaRequest;
import com.example.gestionale_auto.amministrazione.dto.AutomazioneContabileView;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.contabilita.dto.PropostaContabileAutomaticaResponse;
import com.example.gestionale_auto.contabilita.dto.PrimaNotaResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;

/**
 * Orchestra le fasi già isolate da ImportazioneTransazioniService.
 * Gli errori di una fase vengono gestiti soltanto dopo il rollback della relativa
 * transazione, quindi l'esito DA_VERIFICARE può essere salvato in una transazione distinta.
 */
@Service
@RequiredArgsConstructor
public class ImportazioneAutomaticaService {
    private final ImportazioneTransazioniService transazioni;
    private final ObjectMapper objectMapper;

    public DocumentoAmministrativo conferma(ImportazioneConfermaRequest request) {
        DocumentoAmministrativo documento = transazioni.acquisisci(request);
        return automatizzaContabilita(documento.getId());
    }

    public DocumentoAmministrativo conferma(MultipartFile file, ImportazioneConfermaRequest request)
            throws IOException {
        DocumentoAmministrativo documento = transazioni.acquisisci(file, request);
        return automatizzaContabilita(documento.getId());
    }

    /**
     * Riprova esclusivamente l'automazione di un documento già acquisito.
     * La chiave idempotente DOCUMENTO:{id}:CAUSALE:{id} riutilizza la bozza esistente.
     */
    public DocumentoAmministrativo riprova(Long documentoId) {
        DocumentoAmministrativo documento = transazioni.caricaDocumento(documentoId);
        if (documento.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                "Documento archiviato: ripristinarlo con il flusso controllato prima di riprovare l'automazione.");
        }
        JsonNode precedente = leggiSnapshot(documento.getDatiEstratti());
        String stato = precedente.path("automazioneContabile").path("stato").asText();
        if (!"DA_VERIFICARE".equals(stato)) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                "È possibile riprovare soltanto un documento con automazione contabile DA_VERIFICARE.");
        }
        return automatizzaContabilita(documentoId);
    }

    /** Restituisce uno snapshot stabile e tipizzato dello stato di automazione. */
    public AutomazioneContabileView statoAutomazione(Long documentoId) {
        DocumentoAmministrativo documento = transazioni.caricaDocumento(documentoId);
        JsonNode esito = leggiSnapshot(documento.getDatiEstratti()).path("automazioneContabile");
        String stato = esito.path("stato").asText("IN_ATTESA");
        Long primaNotaId = esito.hasNonNull("primaNotaId") ? esito.path("primaNotaId").asLong() : null;
        Long causaleId = esito.hasNonNull("causaleId") ? esito.path("causaleId").asLong() : null;
        String codiceCausale = esito.hasNonNull("codiceCausale") ? esito.path("codiceCausale").asText() : null;
        String motivazione = esito.hasNonNull("motivazione") ? esito.path("motivazione").asText() : null;
        boolean richiesta = esito.path("autocontabilizzazioneRichiesta").asBoolean(false);
        boolean contabilizzata = "CONTABILIZZATA".equals(stato);
        return new AutomazioneContabileView(stato, motivazione, primaNotaId, causaleId,
            codiceCausale, richiesta, contabilizzata, "DA_VERIFICARE".equals(stato));
    }

    private DocumentoAmministrativo automatizzaContabilita(Long documentoId) {
        DocumentoAmministrativo documento = transazioni.caricaDocumento(documentoId);
        if (documento.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                "Documento archiviato: l'automazione contabile è disabilitata.");
        }
        ObjectNode snapshot = snapshot(documento.getDatiEstratti());
        ObjectNode esito = objectMapper.createObjectNode();
        esito.put("stato", "DA_VERIFICARE");
        esito.put("motivazione", "Automazione contabile in corso. Se il processo viene interrotto, riprovare dal documento acquisito.");
        snapshot.set("automazioneContabile", esito);
        transazioni.salvaDatiEstratti(documentoId, serializza(snapshot));

        try {
            PropostaContabileAutomaticaResponse proposta = transazioni.generaProposta(documentoId);
            esito.put("causaleId", proposta.causaleId());
            esito.put("codiceCausale", proposta.codiceCausale());
            esito.put("versioneCausale", proposta.versioneCausale());
            esito.put("confidenzaAbbinamento", proposta.confidenzaAbbinamento());
            esito.put("motivazioneAbbinamento", proposta.motivazioneAbbinamento());
            esito.put("primaNotaId", proposta.proposta().id());
            esito.put("autocontabilizzazioneRichiesta", proposta.autocontabilizza());

            if (proposta.autocontabilizza()) {
                try {
                    transazioni.contabilizza(proposta.proposta().id());
                    esito.put("stato", "CONTABILIZZATA");
                    esito.put("autocontabilizzata", true);
                    esito.remove("motivazione");
                } catch (RuntimeException e) {
                    esito.put("stato", "DA_VERIFICARE");
                    esito.put("autocontabilizzata", false);
                    esito.put("motivazione", messaggioErrore(e));
                }
            } else {
                esito.put("stato", "BOZZA_GENERATA");
                esito.put("autocontabilizzata", false);
                esito.remove("motivazione");
            }
        } catch (RuntimeException e) {
            esito.put("stato", "DA_VERIFICARE");
            esito.put("motivazione", messaggioErrore(e));
        }

        snapshot.set("automazioneContabile", esito);
        return transazioni.salvaDatiEstratti(documentoId, serializza(snapshot));
    }

    private String messaggioErrore(RuntimeException errore) {
        if (errore instanceof ResponseStatusException response && response.getReason() != null
                && !response.getReason().isBlank()) {
            return response.getReason();
        }
        String messaggio = errore.getMessage();
        return messaggio == null || messaggio.isBlank()
            ? "Errore durante l'automazione contabile. È necessaria una verifica manuale."
            : messaggio;
    }

    private ObjectNode snapshot(String datiEstratti) {
        JsonNode root = leggiSnapshot(datiEstratti);
        if (root instanceof ObjectNode objectNode) return objectNode;
        ObjectNode nuovo = objectMapper.createObjectNode();
        if (datiEstratti != null && !datiEstratti.isBlank()) nuovo.put("datiEstrattiOriginaliNonJson", datiEstratti);
        return nuovo;
    }

    private JsonNode leggiSnapshot(String datiEstratti) {
        if (datiEstratti == null || datiEstratti.isBlank()) return objectMapper.createObjectNode();
        try {
            JsonNode root = objectMapper.readTree(datiEstratti);
            return root == null ? objectMapper.createObjectNode() : root;
        } catch (Exception ignored) {
            return objectMapper.createObjectNode();
        }
    }

    private String serializza(ObjectNode snapshot) {
        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (Exception e) {
            throw new IllegalStateException("Impossibile salvare l'esito dell'automazione contabile.", e);
        }
    }
}
