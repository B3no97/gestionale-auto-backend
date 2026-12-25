package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.exception.NotFoundException;
import com.example.gestionale_auto.iva.dto.*;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.model.ConfigurazioneIva.RegimeFiscale;
import com.example.gestionale_auto.iva.repository.ConfigurazioneIvaRepository;
import com.example.gestionale_auto.iva.repository.ConfigurazioneIvaVersioneRepository;
import com.example.gestionale_auto.iva.repository.OperazioneMargineIvaRepository;
import com.example.gestionale_auto.iva.repository.RegimeIvaVeicoloRepository;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@RequiredArgsConstructor
public class GestioneIvaService {
    private static final long CONFIGURAZIONE_ID = 1L;

    private final ConfigurazioneIvaRepository configurazioni;
    private final ConfigurazioneIvaVersioneRepository versioni;
    private final OperazioneMargineIvaRepository operazioniMargine;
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
        if (request.stato() == StatoConfigurazioneIva.CONFERMATA) registraVersione(request);
        ConfigurazioneIva entity = configurazioni.findById(CONFIGURAZIONE_ID)
            .orElseGet(ConfigurazioneIva::new);
        entity.setId(CONFIGURAZIONE_ID);
        entity.setPartitaIva(request.partitaIva().trim());
        entity.setRegimeFiscale(request.regimeFiscale());
        entity.setMetodoMargine(request.metodoMargine());
        entity.setPeriodicita(request.periodicita());
        entity.setStato(request.stato());
        entity.setValidaDal(request.validaDal());
        entity.setNote(request.note());
        entity.setDataOpzioneMetodo(request.dataOpzioneMetodo());
        entity.setRiferimentoOpzioneMetodo(request.riferimentoOpzioneMetodo());
        return risposta(configurazioni.save(entity));
    }

    @Transactional(readOnly = true)
    public List<ConfigurazioneIvaResponse> storicoConfigurazioni() {
        return versioni.findAllByOrderByValidaDalDesc().stream().map(this::risposta).toList();
    }

    private void registraVersione(ConfigurazioneIvaRequest request) {
        var ultima = versioni.findFirstByOrderByValidaDalDesc();
        if (ultima.isPresent() && request.validaDal().isBefore(ultima.get().getValidaDal())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Le configurazioni fiscali storiche sono immutabili: una nuova decorrenza non può precedere l'ultima versione.");
        }
        var esistente = versioni.findByValidaDal(request.validaDal());
        if (esistente.isPresent()) {
            ConfigurazioneIvaVersione v = esistente.get();
            boolean uguale = v.getPartitaIva().equals(request.partitaIva().trim())
                && v.getRegimeFiscale() == request.regimeFiscale()
                && v.getMetodoMargine() == request.metodoMargine()
                && v.getPeriodicita() == request.periodicita()
                && java.util.Objects.equals(v.getDataOpzioneMetodo(), request.dataOpzioneMetodo())
                && java.util.Objects.equals(v.getRiferimentoOpzioneMetodo(), request.riferimentoOpzioneMetodo())
                && java.util.Objects.equals(v.getNote(), request.note());
            if (!uguale) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Esiste già una versione fiscale con la stessa decorrenza. Per modificare il trattamento indicare una nuova data di efficacia.");
            }
            return;
        }
        ConfigurazioneIvaVersione versione = new ConfigurazioneIvaVersione();
        versione.setPartitaIva(request.partitaIva().trim());
        versione.setRegimeFiscale(request.regimeFiscale());
        versione.setMetodoMargine(request.metodoMargine());
        versione.setPeriodicita(request.periodicita());
        versione.setValidaDal(request.validaDal());
        versione.setDataOpzioneMetodo(request.dataOpzioneMetodo());
        versione.setRiferimentoOpzioneMetodo(request.riferimentoOpzioneMetodo());
        versione.setNote(request.note());
        versione.setRegistrataDa(utenteCorrente());
        versioni.save(versione);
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

        RegimeIvaVeicolo esistente = regimiVeicoli.findByAutoId(autoId).orElse(null);
        if (esistente != null && operazioniMargine.existsByAutoIdAndStatoNot(
                autoId, StatoOperazioneMargineIva.STORNATA) && classificazioneModificata(esistente, request)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "La classificazione IVA è già utilizzata da operazioni del margine. Stornare prima le operazioni collegate per poterla modificare.");
        }
        RegimeIvaVeicolo entity = esistente == null ? new RegimeIvaVeicolo() : esistente;
        entity.setAuto(auto);
        entity.setProvenienzaAcquisto(request.provenienzaAcquisto());
        entity.setTrattamento(request.trattamento());
        entity.setMetodoMargine(request.metodoMargine());
        entity.setStatoVerifica(request.statoVerifica());
        entity.setRiferimentoDocumentale(request.riferimentoDocumentale());
        entity.setNoteVerifica(request.noteVerifica());

        if (request.documentoAcquistoId() == null) {
            entity.setDocumentoAcquisto(null);
        } else {
            DocumentoAmministrativo documento = documenti.findById(request.documentoAcquistoId())
                .orElseThrow(() -> new NotFoundException("Documento di acquisto non trovato: " + request.documentoAcquistoId()));
            if (documento.getTipo() != DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO
                    && documento.getTipo() != DocumentoAmministrativo.Tipo.ATTO_ACQUISTO) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Il documento collegato deve essere una fattura o un atto di acquisto");
            }
            entity.setDocumentoAcquisto(documento);
        }

        boolean nuovaValidazione = esistente == null
            || esistente.getStatoVerifica() != StatoVerificaIva.VALIDATO
            || classificazioneModificata(esistente, request);
        if (request.statoVerifica() == StatoVerificaIva.VALIDATO) {
            if (nuovaValidazione) entity.setValidatoIl(java.time.Instant.now());
        } else {
            entity.setValidatoIl(null);
        }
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
                    "Per il regime ordinario il metodo del margine deve essere NON_APPLICABILE");
            }
            if ((request.regimeFiscale() == RegimeFiscale.MARGINE
                    || request.regimeFiscale() == RegimeFiscale.MISTO)
                    && request.metodoMargine() != MetodoMargine.GLOBALE
                    && request.metodoMargine() != MetodoMargine.ANALITICO) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Per il regime del margine o misto selezionare il metodo globale o analitico");
            }
            if (request.metodoMargine() == MetodoMargine.ANALITICO
                    && (request.dataOpzioneMetodo() == null
                        || request.riferimentoOpzioneMetodo() == null
                        || request.riferimentoOpzioneMetodo().isBlank()
                        || request.dataOpzioneMetodo().isAfter(request.validaDal()))) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Per confermare il metodo analitico indicare data e riferimento della comunicazione dell'opzione.");
            }
        }
    }

    private boolean classificazioneModificata(RegimeIvaVeicolo esistente, RegimeIvaVeicoloRequest request) {
        Long documentoId = esistente.getDocumentoAcquisto() == null ? null : esistente.getDocumentoAcquisto().getId();
        return esistente.getProvenienzaAcquisto() != request.provenienzaAcquisto()
            || esistente.getTrattamento() != request.trattamento()
            || esistente.getMetodoMargine() != request.metodoMargine()
            || esistente.getStatoVerifica() != request.statoVerifica()
            || !java.util.Objects.equals(documentoId, request.documentoAcquistoId())
            || !java.util.Objects.equals(esistente.getRiferimentoDocumentale(), request.riferimentoDocumentale())
            || !java.util.Objects.equals(esistente.getNoteVerifica(), request.noteVerifica());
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

    private ConfigurazioneIvaResponse risposta(ConfigurazioneIvaVersione e) {
        return new ConfigurazioneIvaResponse(e.getId(), e.getPartitaIva(), e.getRegimeFiscale(),
            e.getMetodoMargine(), e.getPeriodicita(), StatoConfigurazioneIva.CONFERMATA,
            e.getValidaDal(), e.getNote(), e.getDataOpzioneMetodo(), e.getRiferimentoOpzioneMetodo(),
            e.getRegistrataIl());
    }

    private String utenteCorrente() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String nome = authentication == null ? null : authentication.getName();
        return nome == null || nome.isBlank() ? "utente-non-identificato" : nome.substring(0, Math.min(nome.length(), 150));
    }

    private ConfigurazioneIvaResponse risposta(ConfigurazioneIva e) {
        return new ConfigurazioneIvaResponse(e.getId(), e.getPartitaIva(), e.getRegimeFiscale(),
            e.getMetodoMargine(), e.getPeriodicita(), e.getStato(), e.getValidaDal(), e.getNote(),
            e.getDataOpzioneMetodo(), e.getRiferimentoOpzioneMetodo(), e.getModificatoIl());
    }

    private RegimeIvaVeicoloResponse risposta(RegimeIvaVeicolo e) {
        Auto auto = e.getAuto();
        return new RegimeIvaVeicoloResponse(e.getId(), auto.getId(), auto.getTarga(), auto.getMarca(),
            auto.getModello(), e.getDocumentoAcquisto() == null ? null : e.getDocumentoAcquisto().getId(),
            e.getProvenienzaAcquisto(), e.getTrattamento(), e.getMetodoMargine(), e.getStatoVerifica(),
            e.getRiferimentoDocumentale(), e.getNoteVerifica(), e.getValidatoIl(), e.getModificatoIl());
    }
}
