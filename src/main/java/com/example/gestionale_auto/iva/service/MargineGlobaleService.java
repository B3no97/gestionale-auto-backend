package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.iva.dto.LiquidazioneMargineGlobaleResponse;
import com.example.gestionale_auto.iva.dto.LiquidazioneMargineGlobaleResponse.DettaglioOperazioneMargine;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.ConfigurazioneIvaRepository;
import com.example.gestionale_auto.iva.repository.OperazioneMargineIvaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MargineGlobaleService {
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final ConfigurazioneIvaRepository configurazioni;
    private final OperazioneMargineIvaRepository operazioni;

    @Transactional(readOnly = true)
    public LiquidazioneMargineGlobaleResponse calcola(LocalDate dal, LocalDate al) {
        if (dal == null || al == null || dal.isAfter(al)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Intervallo del periodo non valido.");
        }

        ConfigurazioneIva configurazione = configurazioni.findById(1L)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                "Configurare prima il regime IVA aziendale."));
        if (configurazione.getRegimeFiscale() != ConfigurazioneIva.RegimeFiscale.MARGINE
                || configurazione.getMetodoMargine() != MetodoMargine.GLOBALE
                || configurazione.getPeriodicita() == PeriodicitaIva.DA_VERIFICARE
                || configurazione.getStato() != StatoConfigurazioneIva.CONFERMATA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Per calcolare il margine globale occorre confermare regime, metodo globale e periodicità IVA.");
        }

        verificaPeriodo(dal, al, configurazione.getPeriodicita());

        List<OperazioneMargineIva> validate = operazioni
            .findAllByStatoAndDataOperazioneLessThanEqualOrderByDataOperazioneAscIdAsc(
                StatoOperazioneMargineIva.VALIDATA, al);

        for (OperazioneMargineIva operazione : validate) {
            if (operazione.getMetodoMargineSnapshot() != MetodoMargine.GLOBALE) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Esistono operazioni validate con metodo diverso dal globale. Correggere la classificazione prima del calcolo.");
            }
        }

        LocalDate primoPeriodo = validate.stream().map(OperazioneMargineIva::getDataOperazione)
            .min(LocalDate::compareTo).map(d -> inizioPeriodo(d, configurazione.getPeriodicita()))
            .orElse(dal);
        BigDecimal riportoNegativo = ZERO;
        RiepilogoPeriodo selezionato = null;
        LocalDate periodo = primoPeriodo;

        while (!periodo.isAfter(dal)) {
            LocalDate fine = finePeriodo(periodo, configurazione.getPeriodicita());
            RiepilogoPeriodo riepilogo = riepiloga(validate, periodo, fine);
            BigDecimal marginePeriodo = riepilogo.margine();
            BigDecimal dopoRiporto = marginePeriodo.subtract(riportoNegativo);
            BigDecimal nuovoRiporto = dopoRiporto.signum() < 0 ? dopoRiporto.abs() : ZERO;
            if (periodo.equals(dal)) {
                selezionato = riepilogo.conRiporto(riportoNegativo, dopoRiporto, nuovoRiporto);
                break;
            }
            riportoNegativo = nuovoRiporto;
            periodo = fine.plusDays(1);
        }

        if (selezionato == null) {
            selezionato = riepiloga(validate, dal, al).conRiporto(ZERO, ZERO, ZERO);
        }

        return new LiquidazioneMargineGlobaleResponse(dal, al, configurazione.getPeriodicita().name(),
            selezionato.corrispettivi(), selezionato.acquisti(), selezionato.riparazioni(),
            selezionato.speseAccessorie(), selezionato.rettificheAcquisti(), selezionato.rettificheVendite(),
            selezionato.margine(), selezionato.riportoIniziale(), selezionato.dopoRiporto(),
            selezionato.dopoRiporto().max(ZERO), selezionato.riportoFinale(),
            selezionato.dettagli().size(), selezionato.dettagli(),
            "Prospetto di simulazione non contabilizzato. Non determina da solo l'IVA dovuta: verificare aliquote, operazioni non imponibili/esportazioni, requisiti di accesso al regime e registrazioni fiscali. Il riporto storico è ricostruito esclusivamente dalle operazioni validate presenti in VECTO: eventuali eccedenze negative anteriori al primo documento caricato non sono incluse e dovranno essere inserite con una futura funzione di saldo iniziale. Le operazioni di riparazione e accessorie sono esposte separatamente e incluse nel costo secondo la disciplina del metodo globale.");
    }


    @Transactional(readOnly = true)
    public LiquidazioneMargineGlobaleResponse calcolaPeriodo(
            LocalDate dal, LocalDate al, BigDecimal riportoNegativoIniziale) {
        if (dal == null || al == null || dal.isAfter(al)
                || riportoNegativoIniziale == null || riportoNegativoIniziale.signum() < 0
                || riportoNegativoIniziale.scale() > 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Periodo o riporto negativo iniziale non valido.");
        }
        ConfigurazioneIva configurazione = configurazioni.findById(1L)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                "Configurare prima il regime IVA aziendale."));
        if (configurazione.getRegimeFiscale() != ConfigurazioneIva.RegimeFiscale.MARGINE
                || configurazione.getMetodoMargine() != MetodoMargine.GLOBALE
                || configurazione.getPeriodicita() == PeriodicitaIva.DA_VERIFICARE
                || configurazione.getStato() != StatoConfigurazioneIva.CONFERMATA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Per calcolare il margine globale occorre confermare regime, metodo globale e periodicità IVA.");
        }
        verificaPeriodo(dal, al, configurazione.getPeriodicita());

        List<OperazioneMargineIva> validate = operazioni
            .findAllByStatoAndDataOperazioneLessThanEqualOrderByDataOperazioneAscIdAsc(
                StatoOperazioneMargineIva.VALIDATA, al).stream()
            .filter(o -> !o.getDataOperazione().isBefore(dal))
            .toList();
        for (OperazioneMargineIva operazione : validate) {
            if (operazione.getMetodoMargineSnapshot() != MetodoMargine.GLOBALE) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Nel periodo esistono operazioni validate con metodo diverso dal globale.");
            }
        }
        RiepilogoPeriodo riepilogo = riepiloga(validate, dal, al);
        BigDecimal dopoRiporto = riepilogo.margine().subtract(riportoNegativoIniziale);
        BigDecimal riportoFinale = dopoRiporto.signum() < 0 ? dopoRiporto.abs() : ZERO;
        return new LiquidazioneMargineGlobaleResponse(dal, al, configurazione.getPeriodicita().name(),
            riepilogo.corrispettivi(), riepilogo.acquisti(), riepilogo.riparazioni(),
            riepilogo.speseAccessorie(), riepilogo.rettificheAcquisti(), riepilogo.rettificheVendite(),
            riepilogo.margine(), riportoNegativoIniziale, dopoRiporto, dopoRiporto.max(ZERO),
            riportoFinale, riepilogo.dettagli().size(), riepilogo.dettagli(),
            "Prospetto di periodo destinato alla bozza di chiusura. Non calcola l'IVA dovuta e non sostituisce la verifica delle aliquote, delle operazioni non imponibili/esportazioni e dei requisiti fiscali.");
    }

    private RiepilogoPeriodo riepiloga(List<OperazioneMargineIva> operazioni, LocalDate dal, LocalDate al) {
        BigDecimal vendite = ZERO;
        BigDecimal acquisti = ZERO;
        BigDecimal riparazioni = ZERO;
        BigDecimal accessorie = ZERO;
        BigDecimal rettificheAcquisti = ZERO;
        BigDecimal rettificheVendite = ZERO;
        List<DettaglioOperazioneMargine> dettagli = new ArrayList<>();

        for (OperazioneMargineIva op : operazioni) {
            if (op.getDataOperazione().isBefore(dal) || op.getDataOperazione().isAfter(al)) continue;
            BigDecimal importo = op.getImportoLordo();
            String effetto;
            switch (op.getTipo()) {
                case VENDITA -> { vendite = vendite.add(importo); effetto = "Aumenta i corrispettivi"; }
                case ACQUISTO -> { acquisti = acquisti.add(importo); effetto = "Aumenta gli acquisti"; }
                case RIPARAZIONE -> { riparazioni = riparazioni.add(importo); effetto = "Aumenta le spese di riparazione"; }
                case SPESA_ACCESSORIA -> { accessorie = accessorie.add(importo); effetto = "Aumenta le spese accessorie"; }
                case RETTIFICA_ACQUISTO -> { rettificheAcquisti = rettificheAcquisti.add(importo); effetto = "Riduce gli acquisti"; }
                case RETTIFICA_VENDITA -> { rettificheVendite = rettificheVendite.add(importo); effetto = "Riduce i corrispettivi"; }
                case INTEGRAZIONE_ACQUISTO -> { rettificheAcquisti = rettificheAcquisti.subtract(importo); effetto = "Aumenta gli acquisti"; }
                case INTEGRAZIONE_VENDITA -> { rettificheVendite = rettificheVendite.subtract(importo); effetto = "Aumenta i corrispettivi"; }
                default -> throw new IllegalStateException("Tipo operazione margine non gestito: " + op.getTipo());
            }
            dettagli.add(new DettaglioOperazioneMargine(op.getId(), op.getAuto().getId(),
                op.getAuto().getTarga(), op.getDocumento().getId(), op.getDocumento().getNumeroDocumento(),
                op.getDataOperazione(), op.getTipo(), importo, effetto));
        }

        BigDecimal margine = vendite.subtract(acquisti).subtract(riparazioni).subtract(accessorie)
            .add(rettificheAcquisti).subtract(rettificheVendite);
        return new RiepilogoPeriodo(vendite, acquisti, riparazioni, accessorie, rettificheAcquisti,
            rettificheVendite, margine, ZERO, ZERO, ZERO, dettagli);
    }

    private void verificaPeriodo(LocalDate dal, LocalDate al, PeriodicitaIva periodicita) {
        LocalDate inizio = inizioPeriodo(dal, periodicita);
        LocalDate fine = finePeriodo(inizio, periodicita);
        if (!dal.equals(inizio) || !al.equals(fine)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                periodicita == PeriodicitaIva.MENSILE
                    ? "Indicare un mese solare completo."
                    : "Indicare un trimestre solare completo.");
        }
    }

    private LocalDate inizioPeriodo(LocalDate data, PeriodicitaIva periodicita) {
        if (periodicita == PeriodicitaIva.MENSILE) return data.withDayOfMonth(1);
        int meseInizio = ((data.getMonthValue() - 1) / 3) * 3 + 1;
        return LocalDate.of(data.getYear(), meseInizio, 1);
    }

    private LocalDate finePeriodo(LocalDate inizio, PeriodicitaIva periodicita) {
        return periodicita == PeriodicitaIva.MENSILE
            ? inizio.plusMonths(1).minusDays(1)
            : inizio.plusMonths(3).minusDays(1);
    }

    private record RiepilogoPeriodo(
        BigDecimal corrispettivi, BigDecimal acquisti, BigDecimal riparazioni,
        BigDecimal speseAccessorie, BigDecimal rettificheAcquisti, BigDecimal rettificheVendite,
        BigDecimal margine, BigDecimal riportoIniziale, BigDecimal dopoRiporto,
        BigDecimal riportoFinale, List<DettaglioOperazioneMargine> dettagli
    ) {
        RiepilogoPeriodo conRiporto(BigDecimal iniziale, BigDecimal dopo, BigDecimal finale) {
            return new RiepilogoPeriodo(corrispettivi, acquisti, riparazioni, speseAccessorie,
                rettificheAcquisti, rettificheVendite, margine, iniziale, dopo, finale, dettagli);
        }
    }
}
