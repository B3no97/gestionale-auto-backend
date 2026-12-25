package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class RiconoscimentoVeicoloService {
    private final AutoRepository autoRepository;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public EsitoRiconoscimento riconosci(String datiEstratti) {
        JsonNode root = leggi(datiEstratti);
        if (root == null) {
            return new EsitoRiconoscimento(null, "DA_VERIFICARE",
                "I dati strutturati del documento non sono disponibili.");
        }

        String metodo = testo(root, "metodoEstrazione");
        if ("TESSERACT_OCR".equalsIgnoreCase(metodo)) {
            return new EsitoRiconoscimento(null, "DA_VERIFICARE",
                "I dati del veicolo provengono da OCR: targa e telaio devono essere verificati prima del collegamento automatico.");
        }

        JsonNode veicolo = root.path("veicolo");
        String telaioEstratto = testo(veicolo, "telaio");
        String targaEstratta = testo(veicolo, "targa");
        String telaio = normalizzaTelaio(telaioEstratto);
        String targa = normalizzaTarga(targaEstratta);
        if (telaioEstratto != null && telaio == null) {
            return new EsitoRiconoscimento(null, "DA_VERIFICARE",
                "Il telaio estratto non rispetta il formato VIN di 17 caratteri: il collegamento automatico è stato sospeso.");
        }
        if (targaEstratta != null && targa == null) {
            return new EsitoRiconoscimento(null, "DA_VERIFICARE",
                "La targa estratta non ha un formato utilizzabile: il collegamento automatico è stato sospeso.");
        }
        if (telaio == null && targa == null) {
            return new EsitoRiconoscimento(null, "DA_VERIFICARE",
                "Nel documento non è stato riconosciuto un telaio o una targa utilizzabile per il collegamento al veicolo.");
        }

        Optional<Auto> perTelaio = telaio == null ? Optional.empty()
            : autoRepository.findByTelaioIgnoreCase(telaio);
        Optional<Auto> perTarga = targa == null ? Optional.empty()
            : autoRepository.findByTargaIgnoreCase(targa);

        if (perTelaio.isPresent() && perTarga.isPresent()
                && !perTelaio.get().getId().equals(perTarga.get().getId())) {
            return new EsitoRiconoscimento(null, "CONFLITTO",
                "Il telaio e la targa del documento corrispondono a due veicoli diversi. Nessun collegamento automatico eseguito.");
        }

        if (perTelaio.isPresent()) {
            Auto auto = perTelaio.get();
            if (targa != null && !targa.equals(normalizzaTarga(auto.getTarga()))) {
                return new EsitoRiconoscimento(auto, "ASSOCIATO_TELAIO_TARGA_DIVERSA",
                    "Veicolo riconosciuto tramite telaio esatto, ma la targa del documento è diversa da quella attualmente registrata. Verificare un'eventuale reimmatricolazione.");
            }
            return new EsitoRiconoscimento(auto, "ASSOCIATO_TELAIO",
                "Veicolo riconosciuto tramite numero di telaio esatto.");
        }

        if (perTarga.isPresent()) {
            Auto auto = perTarga.get();
            String telaioEsistente = normalizzaTelaio(auto.getTelaio());
            if (telaio != null && telaioEsistente != null && !telaio.equals(telaioEsistente)) {
                return new EsitoRiconoscimento(null, "CONFLITTO",
                    "La targa corrisponde a un veicolo censito, ma il telaio presente nel documento è diverso. Nessun collegamento automatico eseguito.");
            }
            return new EsitoRiconoscimento(auto, "ASSOCIATO_TARGA",
                telaio == null
                    ? "Veicolo riconosciuto tramite targa esatta."
                    : "Veicolo riconosciuto tramite targa esatta; il telaio non è ancora presente nell'anagrafica del veicolo.");
        }

        return new EsitoRiconoscimento(null, "DA_VERIFICARE",
            "Targa e/o telaio sono stati estratti, ma non corrispondono a un veicolo già censito. Il veicolo non viene creato automaticamente: completare prima i suoi dati anagrafici.");
    }

    public String aggiungiEsitoAlSnapshot(String datiEstratti, EsitoRiconoscimento esito) {
        if (datiEstratti == null || datiEstratti.isBlank()) return datiEstratti;
        try {
            JsonNode parsed = objectMapper.readTree(datiEstratti);
            if (!(parsed instanceof ObjectNode root)) return datiEstratti;
            ObjectNode risultato = objectMapper.createObjectNode();
            risultato.put("stato", esito.stato());
            risultato.put("motivazione", esito.motivazione());
            if (esito.veicolo() != null) {
                risultato.put("veicoloId", esito.veicolo().getId());
                risultato.put("targaRegistrata", esito.veicolo().getTarga());
                if (esito.veicolo().getTelaio() != null) risultato.put("telaioRegistrato", esito.veicolo().getTelaio());
            }
            root.set("riconoscimentoVeicolo", risultato);
            return objectMapper.writeValueAsString(root);
        } catch (Exception e) {
            return datiEstratti;
        }
    }

    private JsonNode leggi(String datiEstratti) {
        if (datiEstratti == null || datiEstratti.isBlank()) return null;
        try {
            JsonNode root = objectMapper.readTree(datiEstratti);
            return root != null && root.isObject() ? root : null;
        } catch (Exception e) {
            return null;
        }
    }

    private String testo(JsonNode node, String campo) {
        JsonNode valore = node == null ? null : node.get(campo);
        if (valore == null || valore.isNull() || valore.isMissingNode()) return null;
        String testo = valore.asText();
        return testo == null || testo.isBlank() ? null : testo.trim();
    }

    private String normalizzaTelaio(String valore) {
        if (valore == null || valore.isBlank()) return null;
        String normalizzato = valore.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        return normalizzato.matches("[A-HJ-NPR-Z0-9]{17}") ? normalizzato : null;
    }

    private String normalizzaTarga(String valore) {
        if (valore == null || valore.isBlank()) return null;
        String normalizzato = valore.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        return normalizzato.length() >= 4 && normalizzato.length() <= 15 ? normalizzato : null;
    }

    public record EsitoRiconoscimento(
        Auto veicolo,
        String stato,
        String motivazione
    ) {}
}
