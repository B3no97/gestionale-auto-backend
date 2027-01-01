package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.iva.dto.RegistrazioneIvaResponse;
import com.example.gestionale_auto.iva.dto.RevisioneIvaDocumentoRequest;
import com.example.gestionale_auto.iva.model.StatoRegistrazioneIva;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@Service
@RequiredArgsConstructor
public class ConfermaIvaSingolaService {
    private final DocumentoAmministrativoRepository documenti;
    private final RegistrazioneIvaRepository registrazioniRepository;
    private final RevisioneIvaService revisione;
    private final RegistrazioneIvaService registrazioni;

    @Transactional
    public Map<String, Object> conferma(Long documentoId, RevisioneIvaDocumentoRequest request) {
        documenti.findByIdForUpdate(documentoId).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Documento non trovato: " + documentoId));
        var existing = registrazioniRepository.findByDocumentoId(documentoId);
        if (existing.isPresent()) {
            RegistrazioneIvaResponse current = registrazioni.perDocumento(documentoId);
            if (current.stato() == StatoRegistrazioneIva.VALIDATA
                    || current.stato() == StatoRegistrazioneIva.CONTABILIZZATA) {
                return Map.of("stato", "IVA_CONFERMATA", "registrazione", current, "idempotente", true);
            }
            if (current.stato() != StatoRegistrazioneIva.DA_VERIFICARE) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Registrazione IVA " + current.stato()
                        + ": il tentativo non è riprendibile. Verificare lo storno/annullamento prima di una nuova conferma.");
            }
            Map<String, Object> snapshotRipreso = revisione.conferma(documentoId, request);
            String reasonRipresa = request.motivo() == null || request.motivo().isBlank()
                ? "Ripresa conferma IVA singola dopo tentativo interrotto" : request.motivo().trim();
            registrazioni.applicaDateDaConfermaSingola(current.id(), request.dataRicezione(), request.dataCompetenzaDetrazione());
            RegistrazioneIvaResponse resumed = registrazioni.validaDaConfermaSingola(current.id(), reasonRipresa);
            return Map.of("stato", "IVA_CONFERMATA", "revisione", snapshotRipreso,
                "registrazione", resumed, "idempotente", true, "ripresa", true);
        }
        Map<String, Object> snapshotConfermato = revisione.conferma(documentoId, request);
        RegistrazioneIvaResponse draft = registrazioni.creaBozzaDaDocumento(documentoId);
        String reason = request.motivo() == null || request.motivo().isBlank()
            ? "Conferma IVA singola da revisione fattura" : request.motivo().trim();
        registrazioni.applicaDateDaConfermaSingola(draft.id(), request.dataRicezione(), request.dataCompetenzaDetrazione());
        RegistrazioneIvaResponse validated = registrazioni.validaDaConfermaSingola(draft.id(), reason);
        return Map.of("stato", "IVA_CONFERMATA", "revisione", snapshotConfermato,
            "registrazione", validated, "idempotente", false);
    }
}
