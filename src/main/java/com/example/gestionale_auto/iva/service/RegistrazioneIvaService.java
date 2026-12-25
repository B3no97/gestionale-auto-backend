package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.exception.NotFoundException;
import com.example.gestionale_auto.iva.dto.RegistrazioneIvaResponse;
import com.example.gestionale_auto.iva.dto.RigaRegistrazioneIvaResponse;
import com.example.gestionale_auto.iva.model.RegistrazioneIva;
import com.example.gestionale_auto.iva.model.RigaRegistrazioneIva;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class RegistrazioneIvaService {
    private final DocumentoAmministrativoRepository documenti;
    private final RegistrazioneIvaRepository registrazioni;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public List<RegistrazioneIvaResponse> elenco() {
        return registrazioni.findAllByOrderByDataRegistrazioneDescIdDesc().stream()
            .map(this::risposta)
            .toList();
    }

    @Transactional(readOnly = true)
    public RegistrazioneIvaResponse perDocumento(Long documentoId) {
        return registrazioni.findByDocumentoId(documentoId)
            .map(this::risposta)
            .orElseThrow(() -> new NotFoundException("Registrazione IVA non trovata per il documento: " + documentoId));
    }

    @Transactional
    public RegistrazioneIvaResponse creaBozzaDaDocumento(Long documentoId) {
        DocumentoAmministrativo documento = documenti.findById(documentoId)
            .orElseThrow(() -> new NotFoundException("Documento non trovato: " + documentoId));

        return registrazioni.findByDocumentoId(documentoId)
            .map(this::risposta)
            .orElseGet(() -> creaDaSnapshot(documento));
    }

    private RegistrazioneIvaResponse creaDaSnapshot(DocumentoAmministrativo documento) {
        if (documento.getDatiEstratti() == null || documento.getDatiEstratti().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Il documento non contiene dati strutturati importati. Non è possibile generare la bozza IVA.");
        }

        JsonNode snapshot;
        try {
            snapshot = objectMapper.readTree(documento.getDatiEstratti());
        } catch (JsonProcessingException e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "I dati estratti del documento non sono un JSON valido.");
        }

        JsonNode campiDocumento = snapshot.path("campiDocumento");
        JsonNode riepiloghi = snapshot.path("riepiloghiIva");
        if (!riepiloghi.isArray() || riepiloghi.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Il documento non contiene righe DatiRiepilogo IVA. Per gli atti PDF la registrazione dovrà essere inserita manualmente.");
        }

        RegistrazioneIva registrazione = new RegistrazioneIva();
        registrazione.setDocumento(documento);
        registrazione.setDataRegistrazione(documento.getDataDocumento());
        registrazione.setValuta(documento.getValuta() == null ? "EUR" : documento.getValuta());
        registrazione.setDirezione(direzione(documento,
            snapshot.path("direzioneConfermata").asText(null),
            campiDocumento.path("direzioneSuggerita").asText(null)));
        registrazione.setTipoDocumentoXml(campiDocumento.path("tipoDocumento").asText(null));
        List<String> avvisi = new ArrayList<>();
        if (registrazione.getDirezione() == RegistrazioneIva.Direzione.DA_VERIFICARE) {
            avvisi.add("Direzione contabile non determinata: verificare se acquisto o vendita.");
        }
        if (registrazione.getTipoDocumentoXml() == null) {
            avvisi.add("Tipo documento FatturaPA non disponibile nello snapshot.");
        }
        int numeroRiga = 0;
        for (JsonNode riepilogo : riepiloghi) {
            numeroRiga++;
            RigaRegistrazioneIva riga = new RigaRegistrazioneIva();
            riga.setNumeroRiga(numeroRiga);
            riga.setAliquotaIva(decimal(riepilogo.path("aliquotaIva")));
            riga.setNatura(text(riepilogo.path("natura")));
            riga.setImponibile(decimal(riepilogo.path("imponibile")));
            riga.setImposta(decimal(riepilogo.path("imposta")));
            riga.setEsigibilitaIva(text(riepilogo.path("esigibilitaIva")));
            riga.setRiferimentoNormativo(text(riepilogo.path("riferimentoNormativo")));
            try {
                riga.setDatiOriginali(objectMapper.writeValueAsString(riepilogo));
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Impossibile conservare il riepilogo IVA originale", e);
            }
            registrazione.aggiungiRiga(riga);
            if (riga.getAliquotaIva() == null && (riga.getNatura() == null || riga.getNatura().isBlank())) {
                avvisi.add("Riga riepilogo " + numeroRiga + ": aliquota e natura non sono valorizzate.");
            }
        }
        registrazione.setAvvisi(avvisi.isEmpty() ? null : String.join("\n", avvisi));
        registrazione.setStato(com.example.gestionale_auto.iva.model.StatoRegistrazioneIva.DA_VERIFICARE);
        return risposta(registrazioni.save(registrazione));
    }

    private RegistrazioneIva.Direzione direzione(DocumentoAmministrativo documento,
                                                   String direzioneConfermata,
                                                   String direzioneSuggerita) {
        if ("ACQUISTO".equalsIgnoreCase(direzioneConfermata)) return RegistrazioneIva.Direzione.ACQUISTO;
        if ("VENDITA".equalsIgnoreCase(direzioneConfermata)) return RegistrazioneIva.Direzione.VENDITA;
        if ("ACQUISTO".equalsIgnoreCase(direzioneSuggerita)) return RegistrazioneIva.Direzione.ACQUISTO;
        if ("VENDITA".equalsIgnoreCase(direzioneSuggerita)) return RegistrazioneIva.Direzione.VENDITA;
        return switch (documento.getTipo()) {
            case FATTURA_ACQUISTO, ATTO_ACQUISTO -> RegistrazioneIva.Direzione.ACQUISTO;
            case FATTURA_VENDITA, ATTO_VENDITA -> RegistrazioneIva.Direzione.VENDITA;
            default -> RegistrazioneIva.Direzione.DA_VERIFICARE;
        };
    }

    private BigDecimal decimal(JsonNode value) {
        if (value == null || value.isMissingNode() || value.isNull() || value.asText().isBlank()) return null;
        try {
            return new BigDecimal(value.asText().trim());
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Valore numerico non valido nel riepilogo IVA: " + value.asText());
        }
    }

    private String text(JsonNode value) {
        return value == null || value.isMissingNode() || value.isNull() || value.asText().isBlank()
            ? null : value.asText().trim();
    }

    private RegistrazioneIvaResponse risposta(RegistrazioneIva e) {
        DocumentoAmministrativo d = e.getDocumento();
        List<RigaRegistrazioneIvaResponse> righe = e.getRighe().stream()
            .map(r -> new RigaRegistrazioneIvaResponse(r.getId(), r.getNumeroRiga(),
                r.getAliquotaIva(), r.getNatura(), r.getImponibile(), r.getImposta(),
                r.getEsigibilitaIva(), r.getRiferimentoNormativo(), r.getDatiOriginali()))
            .toList();
        return new RegistrazioneIvaResponse(e.getId(), d.getId(), d.getNumeroDocumento(),
            d.getDataDocumento(), e.getDirezione(), e.getDataRegistrazione(), e.getTipoDocumentoXml(),
            e.getValuta(), e.getStato(), e.getAvvisi(), righe, e.getCreatoIl(), e.getModificatoIl());
    }
}
