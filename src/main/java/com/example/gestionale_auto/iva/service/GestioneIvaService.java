package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.exception.NotFoundException;
import com.example.gestionale_auto.iva.dto.*;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.model.ConfigurazioneIva.RegimeFiscale;
import com.example.gestionale_auto.iva.repository.ConfigurazioneIvaRepository;
import com.example.gestionale_auto.iva.repository.RegimeIvaVeicoloRepository;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@RequiredArgsConstructor
public class GestioneIvaService {
    private static final long CONFIGURAZIONE_ID = 1L;

    private final ConfigurazioneIvaRepository configurazioni;
    private final RegimeIvaVeicoloRepository regimiVeicoli;
    private final AutoRepository autoRepository;
    private final DocumentoAmministrativoRepository documenti;

    @Transactional(readOnly = true)
    public ConfigurazioneIvaResponse configurazione() {
        return risposta(configurazioni.findById(CONFIGURAZIONE_ID).orElseGet(ConfigurazioneIva::new));
    }

    @Transactional
    public ConfigurazioneIvaResponse salvaConfigurazione(ConfigurazioneIvaRequest request) {
        validaConfigurazione(request);
        var configurazioneEsistente = configurazioni.findById(CONFIGURAZIONE_ID);
        boolean nuovaConfigurazione = configurazioneEsistente.isEmpty();
        ConfigurazioneIva entity = configurazioneEsistente.orElseGet(ConfigurazioneIva::new);
        entity.setId(CONFIGURAZIONE_ID);
        entity.setPartitaIva(request.partitaIva().trim());
        entity.setRegimeFiscale(request.regimeFiscale());
        entity.setMetodoMargine(request.metodoMargine());
        boolean periodicitaModificata = entity.getPeriodicita() != request.periodicita();
        entity.setPeriodicita(request.periodicita());
        RegimeVersamentoTrimestrale regimeVersamento = request.regimeVersamentoTrimestrale() == null
            ? RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542 : request.regimeVersamentoTrimestrale();
        boolean regimeModificato = entity.getRegimeVersamentoTrimestrale() != regimeVersamento;
        entity.setRegimeVersamentoTrimestrale(regimeVersamento);
        entity.setStato(request.stato());
        entity.setValidaDal(request.validaDal());
        entity.setNote(aggiungiNotaSenzaPerdereStorico(entity.getNote(), request.note()));
        if (nuovaConfigurazione || regimeModificato) {
            entity.setNote(aggiungiNotaSenzaPerdereStorico(entity.getNote(),
                "Conferma operativa Simone: regime versamento IVA impostato a " + regimeVersamento
                    + " (aggiornamento " + java.time.Instant.now() + ")."));
        }
        if (nuovaConfigurazione || periodicitaModificata) {
            entity.setNote(aggiungiNotaSenzaPerdereStorico(entity.getNote(),
                "Conferma operativa Simone: periodicità IVA impostata a " + request.periodicita()
                    + " (aggiornamento " + java.time.Instant.now() + ")."));
        }
        return risposta(configurazioni.save(entity));
    }

    /**
     * Le note di configurazione sono append-only: un salvataggio non deve cancellare
     * decisioni o riferimenti precedenti. Se il client rimanda il testo già salvato
     * seguito da nuove righe, viene aggiunto solo il suffisso nuovo.
     */
    private String aggiungiNotaSenzaPerdereStorico(String esistente, String inviata) {
        String oldText = esistente == null ? "" : esistente.trim();
        String newText = inviata == null ? "" : inviata.trim();
        if (newText.isBlank() || newText.equals(oldText)) return esistente;
        String aggiunta = newText.startsWith(oldText) && !oldText.isBlank()
            ? newText.substring(oldText.length()).trim() : newText;
        if (aggiunta.isBlank()) return esistente;
        String entry = "[Aggiornamento " + java.time.Instant.now() + "]\n" + aggiunta;
        String merged = oldText.isBlank() ? entry : oldText + "\n\n" + entry;
        if (merged.length() > 4000) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Le note storiche supererebbero il limite di 4.000 caratteri. Ridurre solo il testo del nuovo aggiornamento; le note esistenti non vengono cancellate.");
        }
        return merged;
    }

    @Transactional(readOnly = true)
    public List<RegimeIvaVeicoloResponse> regimiVeicoli() {
        return regimiVeicoli.findAllByOrderByModificatoIlDesc().stream()
            .map(this::risposta)
            .toList();
    }

    @Transactional(readOnly = true)
    public RegimeIvaVeicoloResponse regimeVeicolo(Long autoId) {
        return regimiVeicoli.findByAutoId(autoId)
            .map(this::risposta)
            .orElseThrow(() -> new NotFoundException("Classificazione IVA non trovata per l'auto: " + autoId));
    }

    @Transactional
    public RegimeIvaVeicoloResponse salvaRegimeVeicolo(Long autoId, RegimeIvaVeicoloRequest request) {
        Auto auto = autoRepository.findById(autoId)
            .orElseThrow(() -> new NotFoundException("Auto non trovata: " + autoId));

        validaRegimeVeicolo(request);

        RegimeIvaVeicolo entity = regimiVeicoli.findByAutoId(autoId).orElseGet(RegimeIvaVeicolo::new);
        entity.setAuto(auto);
        entity.setProvenienzaAcquisto(request.provenienzaAcquisto());
        entity.setTrattamento(request.trattamento());
        entity.setMetodoMargine(request.metodoMargine());
        entity.setStatoVerifica(request.statoVerifica());
        entity.setRiferimentoDocumentale(request.riferimentoDocumentale());
        entity.setNoteVerifica(request.noteVerifica());
        entity.setIdentitaVeicoloVerificata(Boolean.TRUE.equals(request.identitaVeicoloVerificata()));
        entity.setProvenienzaVerificata(Boolean.TRUE.equals(request.provenienzaVerificata()));
        entity.setMancataDetraibilitaDocumentata(Boolean.TRUE.equals(request.mancataDetraibilitaDocumentata()));
        entity.setTipologiaCedente(request.tipologiaCedente());
        entity.setRiferimentoProva(request.riferimentoProva());
        entity.setAttestazione(request.attestazione());

        if (request.documentoAcquistoId() == null) {
            entity.setDocumentoAcquisto(null);
        } else {
            DocumentoAmministrativo documento = documenti.findById(request.documentoAcquistoId())
                .orElseThrow(() -> new NotFoundException("Documento di acquisto non trovato: " + request.documentoAcquistoId()));
            boolean documentoStandard = documento.getTipo() == DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO
                || documento.getTipo() == DocumentoAmministrativo.Tipo.ATTO_ACQUISTO;
            boolean documentoManuale = documento.getTipo() == DocumentoAmministrativo.Tipo.RICEVUTA
                || documento.getTipo() == DocumentoAmministrativo.Tipo.ALTRO;
            if (!documentoStandard && (!documentoManuale
                    || request.riferimentoDocumentale() == null || request.riferimentoDocumentale().isBlank())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Collega una fattura/atto di acquisto oppure, per ricevuta/documento manuale, inserisci il riferimento probatorio.");
            }
            entity.setDocumentoAcquisto(documento);
        }

        boolean proveMargineComplete = entity.isIdentitaVeicoloVerificata()
            && entity.isProvenienzaVerificata()
            && entity.isMancataDetraibilitaDocumentata()
            && entity.getTipologiaCedente() != null && !entity.getTipologiaCedente().isBlank()
            && entity.getRiferimentoProva() != null && !entity.getRiferimentoProva().isBlank()
            && entity.getAttestazione() != null && !entity.getAttestazione().isBlank();
        if (request.trattamento() == TrattamentoIva.REGIME_MARGINE && !proveMargineComplete) {
            entity.setStatoVerifica(StatoVerificaIva.DA_VERIFICARE);
        }
        entity.setValidatoIl(entity.getStatoVerifica() == StatoVerificaIva.VALIDATO
            ? java.time.Instant.now() : null);
        return risposta(regimiVeicoli.save(entity));
    }

    private void validaConfigurazione(ConfigurazioneIvaRequest request) {
        if (request.stato() == StatoConfigurazioneIva.CONFERMATA) {
            if (request.regimeFiscale() == RegimeFiscale.DA_VERIFICARE
                    || request.metodoMargine() == MetodoMargine.DA_VERIFICARE
                    || request.periodicita() == PeriodicitaIva.DA_VERIFICARE
                    || request.validaDal() == null) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Per confermare la configurazione indicare regime, metodo, periodicità e data di decorrenza");
            }
            if (request.regimeFiscale() == RegimeFiscale.ORDINARIO
                    && request.metodoMargine() != MetodoMargine.NON_APPLICABILE) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Il metodo del margine deve essere NON_APPLICABILE se il regime aziendale non è il margine");
            }
            if (request.regimeFiscale() == RegimeFiscale.MARGINE
                    && request.metodoMargine() != MetodoMargine.GLOBALE
                    && request.metodoMargine() != MetodoMargine.ANALITICO) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Per il regime del margine selezionare il metodo globale o analitico");
            }
        }
    }

    private void validaRegimeVeicolo(RegimeIvaVeicoloRequest request) {
        if (request.statoVerifica() != StatoVerificaIva.VALIDATO) return;

        if (request.provenienzaAcquisto() == ProvenienzaAcquisto.DA_VERIFICARE
                || request.trattamento() == TrattamentoIva.DA_VERIFICARE) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Non è possibile validare un veicolo con provenienza o trattamento IVA da verificare");
        }
        if (request.trattamento() == TrattamentoIva.REGIME_MARGINE) {
            if (request.metodoMargine() != MetodoMargine.GLOBALE
                    && request.metodoMargine() != MetodoMargine.ANALITICO) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Per il regime del margine è necessario indicare il metodo applicato");
            }
        } else if (request.metodoMargine() != MetodoMargine.NON_APPLICABILE) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Per un trattamento diverso dal margine il metodo deve essere NON_APPLICABILE");
        }
        if ((request.documentoAcquistoId() == null)
                && (request.riferimentoDocumentale() == null || request.riferimentoDocumentale().isBlank())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Per validare il trattamento è necessario collegare il documento di acquisto o indicarne il riferimento");
        }
    }

    private ConfigurazioneIvaResponse risposta(ConfigurazioneIva e) {
        return new ConfigurazioneIvaResponse(e.getId(), e.getPartitaIva(), e.getRegimeFiscale(),
            e.getMetodoMargine(), e.getPeriodicita(),
            e.getRegimeVersamentoTrimestrale() == null ? RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542 : e.getRegimeVersamentoTrimestrale(),
            e.getStato(), e.getValidaDal(), e.getNote(), e.getModificatoIl());
    }

    private RegimeIvaVeicoloResponse risposta(RegimeIvaVeicolo e) {
        Auto auto = e.getAuto();
        return new RegimeIvaVeicoloResponse(e.getId(), auto.getId(), auto.getTarga(), auto.getMarca(),
            auto.getModello(), e.getDocumentoAcquisto() == null ? null : e.getDocumentoAcquisto().getId(),
            e.getProvenienzaAcquisto(), e.getTrattamento(), e.getMetodoMargine(), e.getStatoVerifica(),
            e.getRiferimentoDocumentale(), e.getNoteVerifica(), e.isIdentitaVeicoloVerificata(), e.isProvenienzaVerificata(),
            e.isMancataDetraibilitaDocumentata(), e.getTipologiaCedente(), e.getRiferimentoProva(), e.getAttestazione(),
            e.getValidatoIl(), e.getModificatoIl());
    }
}
