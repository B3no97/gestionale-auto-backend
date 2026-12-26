package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ImportazioneConfermaRequest;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.dto.PropostaContabileAutomaticaResponse;
import com.example.gestionale_auto.contabilita.dto.PrimaNotaResponse;
import com.example.gestionale_auto.contabilita.service.ContabilitaService;
import com.example.gestionale_auto.contabilita.service.PropostaContabileService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * Confini transazionali espliciti del flusso di importazione.
 *
 * Ogni fase viene invocata tramite il proxy Spring e usa REQUIRES_NEW:
 * l'acquisizione del documento resta committata anche se proposta o contabilizzazione
 * falliscono successivamente.
 */
@Service
@RequiredArgsConstructor
public class ImportazioneTransazioniService {
    private final ImportazioneDocumentoService importazione;
    private final PropostaContabileService proposte;
    private final ContabilitaService contabilita;
    private final DocumentoAmministrativoRepository documenti;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DocumentoAmministrativo acquisisci(ImportazioneConfermaRequest request) {
        return importazione.conferma(request);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DocumentoAmministrativo acquisisci(MultipartFile file, ImportazioneConfermaRequest request)
            throws IOException {
        return importazione.conferma(file, request);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public PropostaContabileAutomaticaResponse generaProposta(Long documentoId) {
        return proposte.generaBozzaAutomatica(documentoId);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public PrimaNotaResponse contabilizza(Long primaNotaId) {
        return contabilita.contabilizza(primaNotaId);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DocumentoAmministrativo caricaDocumento(Long documentoId) {
        return documenti.findById(documentoId)
            .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.NOT_FOUND, "Documento amministrativo non trovato: " + documentoId));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DocumentoAmministrativo salvaDatiEstratti(Long documentoId, String datiEstratti) {
        DocumentoAmministrativo documento = documenti.findByIdForUpdate(documentoId)
            .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.NOT_FOUND, "Documento amministrativo non trovato: " + documentoId));
        documento.setDatiEstratti(datiEstratti);
        return documenti.save(documento);
    }
}
