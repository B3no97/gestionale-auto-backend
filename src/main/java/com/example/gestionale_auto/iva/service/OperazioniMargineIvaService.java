package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.exception.NotFoundException;
import com.example.gestionale_auto.iva.dto.*;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.*;
import com.example.gestionale_auto.model.Auto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.gestionale_auto.repository.AutoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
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
    private final ConfigurazioneIvaRepository configurazioni;
    private final LiquidazioneMargineGlobaleRepository liquidazioni;
    private final ObjectMapper objectMapper;

    @Autowired
    private ProtocolloIvaService protocolli;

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
        if (documento.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Documento archiviato: ripristinarlo prima di collegarlo al registro margine.");
        }
        validaTipoDocumento(request.tipo(), documento.getTipo());
        if (documento.getTipo() == DocumentoAmministrativo.Tipo.ALTRO
                && (request.note() == null || request.note().isBlank())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Per un documento generico/manuale indicare una motivazione e il riferimento probatorio prima di inserirlo nel registro margine.");
        }
        verificaDocumentoVenditaMargine(documento, request.tipo());
        verificaPeriodoNonChiuso(documento.getDataDocumento());
        if (documento.getStato() == DocumentoAmministrativo.Stato.BOZZA) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Non è possibile collegare un documento ancora in bozza al registro del margine.");
        }
        if (request.importoLordo().scale() > 2 || request.importoLordo().signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "L'importo lordo deve essere positivo e avere al massimo due decimali.");
        }
        validaAliquota(request.tipo(), request.aliquotaIva());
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
        operazione.setAliquotaIva(request.aliquotaIva());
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
        if (operazione.getDocumento().getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Documento archiviato: non è possibile validare un'operazione margine collegata.");
        }
        if (operazione.getStato() != StatoOperazioneMargineIva.DA_VERIFICARE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo un'operazione da verificare può essere validata.");
        }
        verificaPeriodoNonChiuso(operazione.getDataOperazione());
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
        if (operazione.getDocumento().getTipo() == DocumentoAmministrativo.Tipo.ALTRO
                && (operazione.getNote() == null || operazione.getNote().isBlank())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Documento generico/manuale privo della motivazione probatoria richiesta.");
        }
        verificaDocumentoVenditaMargine(operazione.getDocumento(), operazione.getTipo());
        validaAliquota(operazione.getTipo(), operazione.getAliquotaIva());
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

        ConfigurazioneIva configurazione = configurazioni.findById(1L).orElse(null);
        if (configurazione != null
                && configurazione.getRegimeFiscale() != ConfigurazioneIva.RegimeFiscale.MARGINE
                && configurazione.getRegimeFiscale() != ConfigurazioneIva.RegimeFiscale.MISTO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "La configurazione aziendale non prevede il regime del margine.");
        }
        if (configurazione != null && configurazione.getStato() == StatoConfigurazioneIva.CONFERMATA
                && configurazione.getMetodoMargine() != regime.getMetodoMargine()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Il metodo del veicolo non coincide con il metodo fiscale aziendale confermato.");
        }

        if (protocolli != null) protocolli.assegna(operazione);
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
        verificaPeriodoNonChiuso(operazione.getDataOperazione());
        if (operazione.getStato() == StatoOperazioneMargineIva.STORNATA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "L'operazione risulta già stornata.");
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

    private void verificaPeriodoNonChiuso(java.time.LocalDate data) {
        if (liquidazioni.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
                StatoLiquidazioneMargineGlobale.CONFERMATA, data, data)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Il periodo IVA è già stato confermato: registrare una rettifica nel periodo aperto, senza modificare la chiusura storica.");
        }
    }


    private void verificaDocumentoVenditaMargine(DocumentoAmministrativo documento, TipoOperazioneMargineIva tipo) {
        boolean vendita = tipo == TipoOperazioneMargineIva.VENDITA
            || tipo == TipoOperazioneMargineIva.RETTIFICA_VENDITA
            || tipo == TipoOperazioneMargineIva.INTEGRAZIONE_VENDITA;
        if (!vendita || documento.getDatiEstratti() == null || documento.getDatiEstratti().isBlank()) return;
        try {
            JsonNode root = objectMapper.readTree(documento.getDatiEstratti());
            JsonNode riepiloghi = root.path("riepiloghiIva");
            if (!riepiloghi.isArray() || riepiloghi.isEmpty()) return;
            boolean trovatoN5 = false;
            for (JsonNode riga : riepiloghi) {
                String natura = riga.path("natura").asText("");
                BigDecimal aliquota = riga.hasNonNull("aliquotaIva")
                    ? new BigDecimal(riga.path("aliquotaIva").asText()) : BigDecimal.ZERO;
                if ("N5".equalsIgnoreCase(natura)) {
                    trovatoN5 = true;
                } else if (!natura.isBlank() || aliquota.signum() > 0) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Il documento di vendita non risulta interamente in regime del margine (N5). Le operazioni non imponibili o con IVA ordinaria non sono ancora gestite dal motore globale.");
                }
            }
            if (!trovatoN5) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "La fattura elettronica di vendita non riporta la natura N5 del regime del margine. Verificare il trattamento fiscale prima di registrarla.");
            }
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Non è stato possibile verificare i riepiloghi IVA del documento di vendita.", e);
        }
    }

    private void validaAliquota(TipoOperazioneMargineIva tipo, BigDecimal aliquota) {
        boolean vendita = tipo == TipoOperazioneMargineIva.VENDITA
            || tipo == TipoOperazioneMargineIva.RETTIFICA_VENDITA
            || tipo == TipoOperazioneMargineIva.INTEGRAZIONE_VENDITA;
        if (vendita && (aliquota == null || aliquota.signum() <= 0
                || aliquota.compareTo(new BigDecimal("100.00")) > 0 || aliquota.scale() > 2)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Per una vendita o rettifica di vendita indicare l'aliquota IVA positiva applicabile al margine.");
        }
        if (!vendita && aliquota != null) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "L'aliquota va indicata solo sulle operazioni di vendita e sulle relative rettifiche.");
        }
    }

    private void validaTipoDocumento(TipoOperazioneMargineIva tipo, DocumentoAmministrativo.Tipo documento) {
        boolean valido = switch (tipo) {
            case ACQUISTO -> documento == DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO
                || documento == DocumentoAmministrativo.Tipo.ATTO_ACQUISTO
                || documento == DocumentoAmministrativo.Tipo.RICEVUTA
                || documento == DocumentoAmministrativo.Tipo.ALTRO;
            case VENDITA -> documento == DocumentoAmministrativo.Tipo.FATTURA_VENDITA
                || documento == DocumentoAmministrativo.Tipo.ATTO_VENDITA
                || documento == DocumentoAmministrativo.Tipo.ALTRO;
            case RIPARAZIONE, SPESA_ACCESSORIA -> documento == DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO
                || documento == DocumentoAmministrativo.Tipo.SPESE
                || documento == DocumentoAmministrativo.Tipo.ALTRO;
            case RETTIFICA_ACQUISTO, RETTIFICA_VENDITA -> documento == DocumentoAmministrativo.Tipo.NOTA_CREDITO
                || documento == DocumentoAmministrativo.Tipo.ALTRO;
            case INTEGRAZIONE_ACQUISTO, INTEGRAZIONE_VENDITA -> documento == DocumentoAmministrativo.Tipo.NOTA_DEBITO
                || documento == DocumentoAmministrativo.Tipo.ALTRO;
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
            documento.getDataDocumento(), e.getTipo(), e.getDataOperazione(), e.getAnnoProtocollo(),
            e.getNumeroProtocollo(), e.getImportoLordo(),
            e.getAliquotaIva(), e.getRiferimentoRiga(), e.getNote(), e.getStato(), e.getMetodoMargineSnapshot(),
            e.getRiferimentoNormativo(), e.getCreataDa(), e.getValidataDa(), e.getValidataIl());
    }
}
