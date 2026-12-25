package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.exception.NotFoundException;
import com.example.gestionale_auto.iva.dto.*;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.*;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
public class OperazioniMargineIvaService {
    private final OperazioneMargineIvaRepository operazioni;
    private final EventoOperazioneMargineIvaRepository eventi;
    private final AutoRepository autoRepository;
    private final DocumentoAmministrativoRepository documenti;
    private final RegimeIvaVeicoloRepository regimiVeicoli;
    private final ConfigurazioneIvaVersioneRepository configurazioni;
    private final CalcoloMargineIvaRepository calcoli;

    @Transactional(readOnly = true)
    public List<OperazioneMargineIvaResponse> elenco() {
        return operazioni.findAllByOrderByDataOperazioneDescIdDesc().stream().map(this::risposta).toList();
    }

    @Transactional(readOnly = true)
    public List<OperazioneMargineIvaResponse> perVeicolo(Long autoId) {
        if (!autoRepository.existsById(autoId)) throw new NotFoundException("Auto non trovata: " + autoId);
        return operazioni.findAllByAutoIdOrderByDataOperazioneDescIdDesc(autoId).stream().map(this::risposta).toList();
    }

    @Transactional
    public OperazioneMargineIvaResponse crea(OperazioneMargineIvaRequest request) {
        Auto auto = autoRepository.findById(request.autoId())
            .orElseThrow(() -> new NotFoundException("Auto non trovata: " + request.autoId()));
        DocumentoAmministrativo documento = documenti.findById(request.documentoId())
            .orElseThrow(() -> new NotFoundException("Documento amministrativo non trovato: " + request.documentoId()));
        validaTipoDocumento(request.tipo(), documento.getTipo());
        if (calcoli.existsByDataInizioLessThanEqualAndDataFineGreaterThanEqualAndStato(
                documento.getDataDocumento(), documento.getDataDocumento(), StatoCalcoloMargineIva.CONFERMATO)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Il periodo del documento ha già un calcolo del margine confermato. Stornare prima il calcolo per aggiungere nuove operazioni.");
        }
        if (documento.getStato() == DocumentoAmministrativo.Stato.BOZZA) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Non è possibile collegare un documento ancora in bozza al registro del margine.");
        }
        if (request.importoLordo().scale() > 2 || request.importoLordo().signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "L'importo lordo deve essere positivo e avere al massimo due decimali.");
        }
        if (operazioni.findByDocumentoIdAndAutoIdAndTipo(documento.getId(), auto.getId(), request.tipo()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Esiste già un'operazione dello stesso tipo per questo veicolo e documento.");
        }

        OperazioneMargineIva operazione = new OperazioneMargineIva();
        operazione.setAuto(auto);
        operazione.setDocumento(documento);
        operazione.setTipo(request.tipo());
        operazione.setDataOperazione(documento.getDataDocumento());
        operazione.setImportoLordo(request.importoLordo());
        operazione.setRiferimentoRiga(request.riferimentoRiga());
        operazione.setNote(request.note());
        operazione.setStato(StatoOperazioneMargineIva.DA_VERIFICARE);
        operazione.setCreataDa(utenteCorrente());
        OperazioneMargineIva salvata = operazioni.save(operazione);
        registraEvento(salvata, EventoOperazioneMargineIva.Tipo.CREAZIONE,
            "Operazione inserita e collegata al documento originale.");
        return risposta(salvata);
    }

    @Transactional
    public OperazioneMargineIvaResponse valida(Long id, String motivo) {
        OperazioneMargineIva operazione = operazioni.findById(id)
            .orElseThrow(() -> new NotFoundException("Operazione del margine non trovata: " + id));
        if (operazione.getStato() != StatoOperazioneMargineIva.DA_VERIFICARE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo un'operazione da verificare può essere validata.");
        }
        RegimeIvaVeicolo regime = regimiVeicoli.findByAutoId(operazione.getAuto().getId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Classificare prima il trattamento IVA del veicolo."));
        if (regime.getStatoVerifica() != StatoVerificaIva.VALIDATO
                || regime.getTrattamento() != TrattamentoIva.REGIME_MARGINE
                || (regime.getMetodoMargine() != MetodoMargine.GLOBALE
                    && regime.getMetodoMargine() != MetodoMargine.ANALITICO)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Il veicolo deve avere una classificazione del margine validata e un metodo esplicito.");
        }
        validaTipoDocumento(operazione.getTipo(), operazione.getDocumento().getTipo());
        if (operazione.getTipo() == TipoOperazioneMargineIva.SPESA_ACCESSORIA_ACQUISTO
                && ((operazione.getRiferimentoRiga() == null || operazione.getRiferimentoRiga().isBlank())
                    && (operazione.getNote() == null || operazione.getNote().isBlank()))) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Descrivere l'inerenza della spesa alla fase di acquisto o di riattamento del veicolo.");
        }
        if (operazione.getTipo() == TipoOperazioneMargineIva.ACQUISTO
                && (regime.getDocumentoAcquisto() == null
                    || !regime.getDocumentoAcquisto().getId().equals(operazione.getDocumento().getId()))) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Il documento dell'operazione di acquisto deve coincidere con il documento collegato alla classificazione fiscale del veicolo.");
        }
        if (operazione.getTipo() == TipoOperazioneMargineIva.VENDITA
                && operazione.getAuto().getStato() != Auto.StatoAuto.Venduta) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Un'operazione di vendita può essere validata solo dopo che il veicolo risulta venduto nel Parco Auto.");
        }

        ConfigurazioneIvaVersione configurazione = configurazioni
            .findFirstByValidaDalLessThanEqualOrderByValidaDalDesc(operazione.getDataOperazione())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                "Manca una configurazione IVA aziendale confermata alla data dell'operazione."));
        if (configurazione.getRegimeFiscale() != ConfigurazioneIva.RegimeFiscale.MARGINE
                && configurazione.getRegimeFiscale() != ConfigurazioneIva.RegimeFiscale.MISTO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "La configurazione aziendale applicabile alla data non prevede il regime del margine.");
        }
        if (configurazione.getMetodoMargine() != regime.getMetodoMargine()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Il metodo del veicolo non coincide con il metodo fiscale aziendale confermato.");
        }

        operazione.setMetodoMargineSnapshot(regime.getMetodoMargine());
        operazione.setRiferimentoNormativo(NormativaIvaService.riferimentiOperazioneMargine(operazione.getDataOperazione()));
        operazione.setStato(StatoOperazioneMargineIva.VALIDATA);
        operazione.setValidataDa(utenteCorrente());
        operazione.setValidataIl(java.time.Instant.now());
        OperazioneMargineIva salvata = operazioni.save(operazione);
        registraEvento(salvata, EventoOperazioneMargineIva.Tipo.VALIDAZIONE, motivo);
        return risposta(salvata);
    }

    @Transactional
    public OperazioneMargineIvaResponse storna(Long id, String motivo) {
        OperazioneMargineIva operazione = operazioni.findById(id)
            .orElseThrow(() -> new NotFoundException("Operazione del margine non trovata: " + id));
        if (operazione.getStato() == StatoOperazioneMargineIva.STORNATA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "L'operazione risulta già stornata.");
        }
        if (calcoli.existsByOperazioniIdAndStato(id, StatoCalcoloMargineIva.CONFERMATO)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "L'operazione è inclusa in un calcolo del margine confermato. Stornare prima il calcolo.");
        }
        operazione.setStato(StatoOperazioneMargineIva.STORNATA);
        OperazioneMargineIva salvata = operazioni.save(operazione);
        registraEvento(salvata, EventoOperazioneMargineIva.Tipo.STORNO, motivo);
        return risposta(salvata);
    }

    @Transactional(readOnly = true)
    public List<EventoOperazioneMargineIvaResponse> eventi(Long id) {
        if (!operazioni.existsById(id)) throw new NotFoundException("Operazione del margine non trovata: " + id);
        return eventi.findAllByOperazioneIdOrderByCreatoIlDesc(id).stream()
            .map(e -> new EventoOperazioneMargineIvaResponse(e.getId(), e.getTipo(), e.getUtente(), e.getMotivo(), e.getCreatoIl()))
            .toList();
    }

    private void validaTipoDocumento(TipoOperazioneMargineIva tipo, DocumentoAmministrativo.Tipo documento) {
        boolean valido = switch (tipo) {
            case ACQUISTO -> documento == DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO
                || documento == DocumentoAmministrativo.Tipo.ATTO_ACQUISTO;
            case VENDITA -> documento == DocumentoAmministrativo.Tipo.FATTURA_VENDITA
                || documento == DocumentoAmministrativo.Tipo.ATTO_VENDITA;
            case RIPARAZIONE, SPESA_ACCESSORIA_ACQUISTO -> documento == DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO
                || documento == DocumentoAmministrativo.Tipo.SPESE;
            case SPESA_ACCESSORIA -> false;
            case RETTIFICA_ACQUISTO, RETTIFICA_VENDITA -> documento == DocumentoAmministrativo.Tipo.NOTA_CREDITO
                || documento == DocumentoAmministrativo.Tipo.NOTA_DEBITO;
        };
        if (!valido) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Il tipo del documento non è coerente con la natura dell'operazione del margine.");
        }
    }

    private void registraEvento(OperazioneMargineIva operazione, EventoOperazioneMargineIva.Tipo tipo, String motivo) {
        EventoOperazioneMargineIva evento = new EventoOperazioneMargineIva();
        evento.setOperazione(operazione);
        evento.setTipo(tipo);
        evento.setUtente(utenteCorrente());
        evento.setMotivo(motivo);
        eventi.save(evento);
    }

    private String utenteCorrente() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String nome = authentication == null ? null : authentication.getName();
        return nome == null || nome.isBlank() ? "utente-non-identificato" : nome.substring(0, Math.min(nome.length(), 150));
    }

    private OperazioneMargineIvaResponse risposta(OperazioneMargineIva e) {
        Auto auto = e.getAuto();
        DocumentoAmministrativo documento = e.getDocumento();
        return new OperazioneMargineIvaResponse(e.getId(), auto.getId(), auto.getTarga(),
            auto.getMarca() + " " + auto.getModello(), documento.getId(), documento.getNumeroDocumento(),
            documento.getDataDocumento(), e.getTipo(), e.getDataOperazione(), e.getImportoLordo(),
            e.getRiferimentoRiga(), e.getNote(), e.getStato(), e.getMetodoMargineSnapshot(),
            e.getRiferimentoNormativo(), e.getCreataDa(), e.getValidataDa(), e.getValidataIl());
    }
}
