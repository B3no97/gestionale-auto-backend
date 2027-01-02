package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.VeicoloImportazioneView;
import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.repository.ImportazioneDocumentaleRepository;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class VeicoloImportazioneService {
    private final AutoRepository autoRepository;
    private final ImportazioneDocumentaleRepository importazioni;
    private final ObjectMapper mapper;

    @Transactional(readOnly = true)
    public List<VeicoloImportazioneView> cercaPerTarga(String targa) { return cercaPerTarga(targa, null); }

    public List<VeicoloImportazioneView> cercaPerTarga(String targa, Integer riga) {
        String normalized = normalizzaTarga(targa);
        if (normalized.isBlank()) throw errore(HttpStatus.BAD_REQUEST, "TARGA_OBBLIGATORIA",
            "Inserire una targa da cercare.", null);
        List<VeicoloImportazioneView> found = autoRepository.findAll().stream()
            .filter(auto -> normalizzaTarga(auto.getTarga()).equals(normalized))
            .map(auto -> view(auto, "TROVATO", null, "Veicolo trovato nell'inventario VECTO.", null))
            .toList();
        return found.isEmpty() ? List.of(erroreView("TARGA_NON_TROVATA",
            "Nessun veicolo presente nell'inventario VECTO corrisponde alla targa " + targa.trim() + ".", riga)) : found;
    }

    @Transactional(readOnly = true)
    public VeicoloImportazioneView proposta(Long importazioneId) {
        ImportazioneDocumentale item = importazioni.findById(importazioneId)
            .orElseThrow(() -> errore(HttpStatus.NOT_FOUND, "IMPORTAZIONE_NON_TROVATA",
                "Importazione non trovata: " + importazioneId, null));
        JsonNode root = leggi(item);
        JsonNode vehicle = root.path("veicolo");
        if (vehicle.isMissingNode() || vehicle.isNull() || vehicle.isEmpty()) vehicle = root.path("campiDocumento").path("veicolo");
        String plate = prima(vehicle, "targa", "Targa", "numeroTarga");
        String vin = prima(vehicle, "telaio", "numeroTelaio", "VIN", "vin");
        if (plate.isBlank() && vin.isBlank()) return erroreView("DATI_VEICOLO_ASSENTI",
            "Il documento non contiene targa o numero di telaio utilizzabili: selezionare manualmente un veicolo dall'inventario.", null);
        List<Auto> byPlate = plate.isBlank() ? List.of() : cerca(plate, null);
        List<Auto> byVin = vin.isBlank() ? List.of() : cerca(null, vin);
        Auto plateMatch = byPlate.size() == 1 ? byPlate.get(0) : null;
        Auto vinMatch = byVin.size() == 1 ? byVin.get(0) : null;
        if (!plate.isBlank() && byPlate.isEmpty() && !vin.isBlank() && byVin.isEmpty())
            return erroreView("TARGA_NON_TROVATA", "La targa " + plate + " e il telaio " + vin
                + " non risultano nell'inventario VECTO. Verificare i dati o cercare manualmente.", null);
        if (!plate.isBlank() && byPlate.size() > 1 || !vin.isBlank() && byVin.size() > 1)
            return erroreView("VEICOLO_INCOERENTE", "Gli identificativi del documento producono più corrispondenze nell'inventario; collegamento automatico bloccato.", null);
        if (!plate.isBlank() && !vin.isBlank()
                && (plateMatch == null || vinMatch == null
                    || !Objects.equals(plateMatch.getId(), vinMatch.getId())))
            return erroreView("VEICOLO_INCOERENTE", "Targa e numero di telaio devono identificare lo stesso veicolo presente nell'inventario. Verificare entrambi gli identificativi prima della selezione.", null);
        Auto match = plateMatch != null ? plateMatch : vinMatch;
        if (match == null) return erroreView("TARGA_NON_TROVATA",
            "Nessun veicolo corrisponde agli identificativi estratti. È richiesta una ricerca e selezione manuale.", null);
        return view(match, "PROPOSTO", null,
            "Corrispondenza esatta con i dati del documento. La proposta non seleziona né crea automaticamente il veicolo.", null);
    }

    @Transactional(readOnly = true)
    public VeicoloImportazioneView validaSelezione(Long importazioneId, Long veicoloId, Integer riga) {
        if (veicoloId == null) return erroreView("VEICOLO_MANCANTE",
            "Per classificare la riga N5 come margine è obbligatorio selezionare un veicolo esistente.", riga);
        ImportazioneDocumentale item = importazioni.findById(importazioneId)
            .orElseThrow(() -> errore(HttpStatus.NOT_FOUND, "IMPORTAZIONE_NON_TROVATA",
                "Importazione non trovata: " + importazioneId, riga));
        Auto selected = autoRepository.findById(veicoloId).orElse(null);
        if (selected == null) return erroreView("VEICOLO_MANCANTE",
            "Il veicolo selezionato #" + veicoloId + " non esiste nell'inventario VECTO.", riga);
        JsonNode root = leggi(item);
        JsonNode vehicle = root.path("veicolo");
        if (vehicle.isMissingNode() || vehicle.isNull() || vehicle.isEmpty()) vehicle = root.path("campiDocumento").path("veicolo");
        String plate = normalizzaTarga(prima(vehicle, "targa", "Targa", "numeroTarga"));
        String vin = normalizzaTarga(prima(vehicle, "telaio", "numeroTelaio", "VIN", "vin"));
        if (!plate.isBlank() && !normalizzaTarga(selected.getTarga()).equals(plate))
            return erroreView("VEICOLO_INCOERENTE", "Il veicolo selezionato ha targa " + selected.getTarga()
                + ", diversa dalla targa " + plate + " estratta dal documento.", riga);
        if (!vin.isBlank() && !normalizzaTarga(selected.getNumeroTelaio()).equals(vin))
            return erroreView("VEICOLO_INCOERENTE", "Il veicolo selezionato non coincide con il numero di telaio "
                + vin + " estratto dal documento.", riga);
        return view(selected, "VALIDO", null,
            "Veicolo esistente e coerente con gli identificativi presenti nel documento. Restano obbligatorie le prove documentali N5.", riga);
    }

    private List<Auto> cerca(String plate, String vin) {
        String p = normalizzaTarga(plate), v = normalizzaTarga(vin);
        return autoRepository.findAll().stream().filter(a ->
            (!p.isBlank() && normalizzaTarga(a.getTarga()).equals(p))
            || (!v.isBlank() && normalizzaTarga(a.getNumeroTelaio()).equals(v))).toList();
    }

    private JsonNode leggi(ImportazioneDocumentale item) {
        try { return item.getAnteprimaJson() == null ? mapper.createObjectNode() : mapper.readTree(item.getAnteprimaJson()); }
        catch (Exception ex) { throw errore(HttpStatus.CONFLICT, "ANTEPRIMA_NON_LEGGIBILE",
            "Dati estratti dell'importazione non leggibili: ripetere l'analisi del documento.", null); }
    }

    private String prima(JsonNode node, String... names) {
        for (String name : names) if (node.hasNonNull(name) && !node.path(name).asText().isBlank()) return node.path(name).asText().trim();
        return "";
    }

    private String normalizzaTarga(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
            .toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    private VeicoloImportazioneView view(Auto auto, String stato, String code, String message, Integer row) {
        return new VeicoloImportazioneView(auto.getId(), auto.getTarga(), auto.getNumeroTelaio(),
            auto.getMarca(), auto.getModello(), stato,
            auto.getStato() == null ? null : auto.getStato().name(), code, message, row);
    }

    private VeicoloImportazioneView erroreView(String code, String message, Integer row) {
        return new VeicoloImportazioneView(null, null, null, null, null, "DA_VERIFICARE", null, code, message, row);
    }

    private ResponseStatusException errore(HttpStatus status, String code, String message, Integer row) {
        return new ResponseStatusException(status, code + ": " + message + (row == null ? "" : " (riga " + row + ")"));
    }
}
