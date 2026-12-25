package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.iva.dto.CreaLiquidazioneMargineGlobaleRequest;
import com.example.gestionale_auto.iva.dto.LiquidazioneMargineGlobaleResponse;
import com.example.gestionale_auto.iva.dto.LiquidazioneMargineGlobaleSalvataResponse;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.LiquidazioneMargineGlobaleRepository;
import com.example.gestionale_auto.iva.repository.OperazioneMargineIvaRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class LiquidazioneMargineGlobaleService {
    private final LiquidazioneMargineGlobaleRepository liquidazioni;
    private final OperazioneMargineIvaRepository operazioni;
    private final MargineGlobaleService calcoli;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public List<LiquidazioneMargineGlobaleSalvataResponse> elenco() {
        return liquidazioni.findAllByOrderByDalDesc().stream().map(this::risposta).toList();
    }

    @Transactional
    public LiquidazioneMargineGlobaleSalvataResponse creaBozza(CreaLiquidazioneMargineGlobaleRequest request) {
        validaIntervallo(request.dal(), request.al());
        if (liquidazioni.existsByStatoNotAndDalLessThanEqualAndAlGreaterThanEqual(
                StatoLiquidazioneMargineGlobale.ANNULLATA, request.al(), request.dal())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Esiste già una liquidazione, anche in bozza, che si sovrappone al periodo richiesto.");
        }

        BigDecimal riportoIniziale = determinaRiportoIniziale(request.dal(), request.riportoNegativoIniziale());
        verificaOperazioniIncomplete(request.dal(), request.al());
        LiquidazioneMargineGlobaleResponse prospetto =
            calcoli.calcolaPeriodo(request.dal(), request.al(), riportoIniziale);

        LiquidazioneMargineGlobale entity = new LiquidazioneMargineGlobale();
        entity.setDal(prospetto.dal());
        entity.setAl(prospetto.al());
        entity.setPeriodicita(PeriodicitaIva.valueOf(prospetto.periodicita()));
        entity.setStato(StatoLiquidazioneMargineGlobale.BOZZA);
        entity.setRiportoNegativoIniziale(riportoIniziale);
        applicaRisultato(entity, prospetto);
        entity.setCreataDa(utenteCorrente());
        return risposta(liquidazioni.save(entity));
    }

    @Transactional
    public LiquidazioneMargineGlobaleSalvataResponse conferma(Long id) {
        LiquidazioneMargineGlobale entity = liquidazioni.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                "Bozza di liquidazione del margine non trovata."));
        if (entity.getStato() != StatoLiquidazioneMargineGlobale.BOZZA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Solo una bozza può essere confermata.");
        }
        verificaSequenzaPrecedente(entity.getDal(), entity.getRiportoNegativoIniziale());
        verificaOperazioniIncomplete(entity.getDal(), entity.getAl());

        LiquidazioneMargineGlobaleResponse prospetto =
            calcoli.calcolaPeriodo(entity.getDal(), entity.getAl(), entity.getRiportoNegativoIniziale());
        applicaRisultato(entity, prospetto);
        entity.setStato(StatoLiquidazioneMargineGlobale.CONFERMATA);
        entity.setConfermataDa(utenteCorrente());
        entity.setConfermataIl(Instant.now());
        return risposta(liquidazioni.save(entity));
    }


    @Transactional
    public LiquidazioneMargineGlobaleSalvataResponse annulla(Long id, String motivo) {
        LiquidazioneMargineGlobale entity = liquidazioni.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                "Bozza di liquidazione del margine non trovata."));
        if (entity.getStato() != StatoLiquidazioneMargineGlobale.BOZZA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "È possibile annullare solo una bozza non confermata.");
        }
        if (motivo == null || motivo.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Indicare il motivo dell'annullamento della bozza.");
        }
        entity.setStato(StatoLiquidazioneMargineGlobale.ANNULLATA);
        entity.setAnnullataDa(utenteCorrente());
        entity.setAnnullataIl(Instant.now());
        entity.setMotivoAnnullamento(motivo.length() > 1000 ? motivo.substring(0, 1000) : motivo);
        return risposta(liquidazioni.save(entity));
    }

    private BigDecimal determinaRiportoIniziale(LocalDate dal, BigDecimal richiesto) {
        var precedente = liquidazioni.findTopByStatoNotAndAlBeforeOrderByAlDesc(StatoLiquidazioneMargineGlobale.ANNULLATA, dal);
        if (precedente.isPresent()) {
            LiquidazioneMargineGlobale p = precedente.get();
            if (p.getStato() != StatoLiquidazioneMargineGlobale.CONFERMATA) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La liquidazione precedente deve essere confermata prima di procedere.");
            }
            if (!p.getAl().plusDays(1).equals(dal)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Per chiudere questo periodo occorre prima completare tutti i periodi precedenti senza salti.");
            }
            if (richiesto != null && richiesto.compareTo(p.getEccedenzaNegativaDaRiportare()) != 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Il riporto iniziale è determinato automaticamente dalla liquidazione precedente.");
            }
            return p.getEccedenzaNegativaDaRiportare();
        }
        if (richiesto == null || richiesto.signum() < 0 || richiesto.scale() > 2) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Per la prima liquidazione inserire il saldo negativo iniziale risultante dalla contabilità precedente, anche pari a zero.");
        }
        return richiesto;
    }

    private void verificaSequenzaPrecedente(LocalDate dal, BigDecimal riportoAtteso) {
        var precedente = liquidazioni.findTopByStatoNotAndAlBeforeOrderByAlDesc(StatoLiquidazioneMargineGlobale.ANNULLATA, dal);
        if (precedente.isPresent()) {
            LiquidazioneMargineGlobale p = precedente.get();
            if (p.getStato() != StatoLiquidazioneMargineGlobale.CONFERMATA
                    || !p.getAl().plusDays(1).equals(dal)
                    || p.getEccedenzaNegativaDaRiportare().compareTo(riportoAtteso) != 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La liquidazione precedente non è confermata o il riporto non coincide.");
            }
        }
    }

    private void verificaOperazioniIncomplete(LocalDate dal, LocalDate al) {
        boolean incomplete = operazioni.findAllByDataOperazioneBetweenOrderByDataOperazioneAscIdAsc(dal, al)
            .stream().anyMatch(o -> o.getStato() == StatoOperazioneMargineIva.DA_VERIFICARE);
        if (incomplete) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Nel periodo ci sono operazioni del margine ancora da verificare. Completarle prima della chiusura.");
        }
    }

    private void validaIntervallo(LocalDate dal, LocalDate al) {
        if (dal == null || al == null || dal.isAfter(al)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Intervallo del periodo non valido.");
        }
    }

    private void applicaRisultato(LiquidazioneMargineGlobale entity, LiquidazioneMargineGlobaleResponse prospetto) {
        entity.setMargineDelPeriodo(prospetto.margineDelPeriodo());
        entity.setMargineDopoRiporto(prospetto.margineDopoRiporto());
        entity.setMarginePositivoLordo(prospetto.marginePositivoLordo());
        entity.setEccedenzaNegativaDaRiportare(prospetto.eccedenzaNegativaDaRiportare());
        try {
            objectMapper.findAndRegisterModules();
            entity.setDatiSnapshot(objectMapper.writeValueAsString(prospetto));
        } catch (Exception e) {
            throw new IllegalStateException("Impossibile salvare lo snapshot della liquidazione del margine.", e);
        }
    }

    private LiquidazioneMargineGlobaleSalvataResponse risposta(LiquidazioneMargineGlobale entity) {
        try {
            objectMapper.findAndRegisterModules();
            LiquidazioneMargineGlobaleResponse prospetto =
                objectMapper.readValue(entity.getDatiSnapshot(), LiquidazioneMargineGlobaleResponse.class);
            return new LiquidazioneMargineGlobaleSalvataResponse(entity.getId(), entity.getStato(), prospetto,
                entity.getCreataDa(), entity.getCreataIl(), entity.getConfermataDa(), entity.getConfermataIl(),
                entity.getAnnullataDa(), entity.getAnnullataIl(), entity.getMotivoAnnullamento());
        } catch (Exception e) {
            throw new IllegalStateException("Impossibile leggere lo snapshot della liquidazione del margine.", e);
        }
    }

    private String utenteCorrente() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String nome = authentication == null ? null : authentication.getName();
        return nome == null || nome.isBlank() ? "utente-non-identificato"
            : nome.substring(0, Math.min(nome.length(), 150));
    }
}
