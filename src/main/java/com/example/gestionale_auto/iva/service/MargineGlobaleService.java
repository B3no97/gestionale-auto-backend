package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.iva.dto.LiquidazioneMargineGlobaleResponse;
import com.example.gestionale_auto.iva.dto.LiquidazioneMargineGlobaleResponse.DettaglioOperazioneMargine;
import com.example.gestionale_auto.iva.dto.LiquidazioneMargineGlobaleResponse.RipartizioneMargineAliquota;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.ConfigurazioneIvaRepository;
import com.example.gestionale_auto.iva.repository.OperazioneMargineIvaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Service
@RequiredArgsConstructor
public class MargineGlobaleService {
    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final BigDecimal CENTO = new BigDecimal("100.00");

    private final ConfigurazioneIvaRepository configurazioni;
    private final OperazioneMargineIvaRepository operazioni;

    @Transactional(readOnly = true)
    public LiquidazioneMargineGlobaleResponse calcola(LocalDate dal, LocalDate al) {
        verificaConfigurazione(dal, al);
        ConfigurazioneIva configurazione = configurazioni.findById(1L).orElseThrow();
        List<OperazioneMargineIva> validate = operazioni
            .findAllByStatoAndDataOperazioneLessThanEqualOrderByDataOperazioneAscIdAsc(
                StatoOperazioneMargineIva.VALIDATA, al);
        verificaMetodoGlobale(validate);

        LocalDate primoPeriodo = validate.stream().map(OperazioneMargineIva::getDataOperazione)
            .min(LocalDate::compareTo).map(d -> inizioPeriodo(d, configurazione.getPeriodicita()))
            .orElse(dal);
        BigDecimal riportoNegativo = ZERO;
        RiepilogoPeriodo selezionato = null;
        LocalDate periodo = primoPeriodo;

        while (!periodo.isAfter(dal)) {
            LocalDate fine = finePeriodo(periodo, configurazione.getPeriodicita());
            RiepilogoPeriodo riepilogo = riepiloga(validate, periodo, fine);
            BigDecimal dopoRiporto = riepilogo.margine().subtract(riportoNegativo);
            BigDecimal nuovoRiporto = dopoRiporto.signum() < 0 ? dopoRiporto.abs() : ZERO;
            if (periodo.equals(dal)) {
                selezionato = riepilogo;
                return risposta(dal, al, configurazione.getPeriodicita(), selezionato,
                    riportoNegativo, dopoRiporto, nuovoRiporto,
                    "Simulazione storica ricostruita dalle sole operazioni validate presenti in VECTO. Eventuali eccedenze anteriori al primo documento caricato non sono incluse.");
            }
            riportoNegativo = nuovoRiporto;
            periodo = fine.plusDays(1);
        }

        RiepilogoPeriodo vuoto = riepiloga(validate, dal, al);
        return risposta(dal, al, configurazione.getPeriodicita(), vuoto, ZERO, ZERO, ZERO,
            "Simulazione storica ricostruita dalle sole operazioni validate presenti in VECTO.");
    }

    @Transactional(readOnly = true)
    public LiquidazioneMargineGlobaleResponse calcolaPeriodo(
            LocalDate dal, LocalDate al, BigDecimal riportoNegativoIniziale) {
        if (riportoNegativoIniziale == null || riportoNegativoIniziale.signum() < 0
                || riportoNegativoIniziale.scale() > 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Riporto negativo iniziale non valido.");
        }
        verificaConfigurazione(dal, al);
        ConfigurazioneIva configurazione = configurazioni.findById(1L).orElseThrow();
        List<OperazioneMargineIva> validate = operazioni
            .findAllByStatoAndDataOperazioneLessThanEqualOrderByDataOperazioneAscIdAsc(
                StatoOperazioneMargineIva.VALIDATA, al).stream()
            .filter(o -> !o.getDataOperazione().isBefore(dal))
            .toList();
        verificaMetodoGlobale(validate);
        RiepilogoPeriodo riepilogo = riepiloga(validate, dal, al);
        BigDecimal dopoRiporto = riepilogo.margine().subtract(riportoNegativoIniziale);
        BigDecimal riportoFinale = dopoRiporto.signum() < 0 ? dopoRiporto.abs() : ZERO;
        return risposta(dal, al, configurazione.getPeriodicita(), riepilogo,
            riportoNegativoIniziale, dopoRiporto, riportoFinale,
            "Prospetto di periodo destinato alla chiusura gestionale. Le operazioni non imponibili e le esportazioni non sono ancora gestite e devono essere escluse da questo calcolo.");
    }

    private LiquidazioneMargineGlobaleResponse risposta(
            LocalDate dal, LocalDate al, PeriodicitaIva periodicita, RiepilogoPeriodo r,
            BigDecimal riportoIniziale, BigDecimal dopoRiporto, BigDecimal riportoFinale,
            String avvertenza) {
        List<RipartizioneMargineAliquota> ripartizioni =
            ripartisciMarginePerAliquota(r.corrispettiviPerAliquota(), dopoRiporto.max(ZERO));
        BigDecimal imponibile = ripartizioni.stream().map(RipartizioneMargineAliquota::imponibile)
            .reduce(ZERO, BigDecimal::add);
        BigDecimal imposta = ripartizioni.stream().map(RipartizioneMargineAliquota::imposta)
            .reduce(ZERO, BigDecimal::add);

        return new LiquidazioneMargineGlobaleResponse(dal, al, periodicita.name(),
            r.corrispettivi(), r.acquisti(), r.riparazioni(), r.speseAccessorie(),
            r.rettificheAcquisti(), r.rettificheVendite(), r.margine(), riportoIniziale,
            dopoRiporto, dopoRiporto.max(ZERO), imponibile, imposta, riportoFinale,
            r.dettagli().size(), r.dettagli(), ripartizioni, avvertenza);
    }

    private List<RipartizioneMargineAliquota> ripartisciMarginePerAliquota(
            Map<BigDecimal, BigDecimal> corrispettiviPerAliquota, BigDecimal marginePositivo) {
        if (marginePositivo.signum() <= 0) return List.of();
        BigDecimal totaleCorrispettivi = corrispettiviPerAliquota.values().stream()
            .reduce(ZERO, BigDecimal::add);
        if (totaleCorrispettivi.signum() <= 0 || corrispettiviPerAliquota.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Non è possibile ripartire un margine positivo: mancano corrispettivi di vendita con aliquota IVA.");
        }
        if (corrispettiviPerAliquota.values().stream().anyMatch(v -> v.signum() <= 0)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Le rettifiche hanno prodotto corrispettivi non positivi per una delle aliquote. Verificare le note collegate.");
        }

        BigDecimal corrispettivoMaggiore = corrispettiviPerAliquota.values().stream()
            .max(BigDecimal::compareTo).orElseThrow();
        BigDecimal sommaPercentuali = ZERO;
        BigDecimal sommaMargini = ZERO;
        List<RipartizioneMargineAliquota> risultati = new ArrayList<>();
        List<Map.Entry<BigDecimal, BigDecimal>> voci = new ArrayList<>(corrispettiviPerAliquota.entrySet());

        for (int i = 0; i < voci.size(); i++) {
            Map.Entry<BigDecimal, BigDecimal> voce = voci.get(i);
            boolean aliquotaMaggiore = voce.getValue().compareTo(corrispettivoMaggiore) == 0
                && voci.stream().filter(v -> v.getValue().compareTo(corrispettivoMaggiore) == 0)
                    .findFirst().orElseThrow().getKey().compareTo(voce.getKey()) == 0;

            BigDecimal percentuale;
            if (aliquotaMaggiore) {
                percentuale = CENTO.subtract(sommaPercentuali);
            } else {
                percentuale = voce.getValue().multiply(CENTO)
                    .divide(totaleCorrispettivi, 2, RoundingMode.HALF_UP);
                sommaPercentuali = sommaPercentuali.add(percentuale);
            }

            BigDecimal margineLordo;
            if (aliquotaMaggiore) {
                margineLordo = marginePositivo.subtract(sommaMargini);
            } else {
                margineLordo = marginePositivo.multiply(percentuale)
                    .divide(CENTO, 2, RoundingMode.HALF_UP);
                sommaMargini = sommaMargini.add(margineLordo);
            }

            BigDecimal imponibile = margineLordo.multiply(CENTO)
                .divide(CENTO.add(voce.getKey()), 2, RoundingMode.HALF_UP);
            BigDecimal imposta = margineLordo.subtract(imponibile);
            risultati.add(new RipartizioneMargineAliquota(voce.getKey(), voce.getValue(),
                percentuale, margineLordo, imponibile, imposta));
        }
        return risultati;
    }

    private RiepilogoPeriodo riepiloga(List<OperazioneMargineIva> operazioni, LocalDate dal, LocalDate al) {
        BigDecimal vendite = ZERO;
        BigDecimal acquisti = ZERO;
        BigDecimal riparazioni = ZERO;
        BigDecimal accessorie = ZERO;
        BigDecimal rettificheAcquisti = ZERO;
        BigDecimal rettificheVendite = ZERO;
        Map<BigDecimal, BigDecimal> corrispettiviPerAliquota = new TreeMap<>();
        List<DettaglioOperazioneMargine> dettagli = new ArrayList<>();

        for (OperazioneMargineIva op : operazioni) {
            if (op.getDataOperazione().isBefore(dal) || op.getDataOperazione().isAfter(al)) continue;
            BigDecimal importo = op.getImportoLordo();
            String effetto;
            switch (op.getTipo()) {
                case VENDITA -> {
                    vendite = vendite.add(importo);
                    aggiungiCorrispettivo(corrispettiviPerAliquota, op, importo);
                    effetto = "Aumenta i corrispettivi";
                }
                case ACQUISTO -> { acquisti = acquisti.add(importo); effetto = "Aumenta gli acquisti"; }
                case RIPARAZIONE -> { riparazioni = riparazioni.add(importo); effetto = "Aumenta le spese di riparazione"; }
                case SPESA_ACCESSORIA -> { accessorie = accessorie.add(importo); effetto = "Aumenta le spese accessorie"; }
                case RETTIFICA_ACQUISTO -> { rettificheAcquisti = rettificheAcquisti.add(importo); effetto = "Riduce gli acquisti"; }
                case RETTIFICA_VENDITA -> {
                    rettificheVendite = rettificheVendite.add(importo);
                    aggiungiCorrispettivo(corrispettiviPerAliquota, op, importo.negate());
                    effetto = "Riduce i corrispettivi";
                }
                case INTEGRAZIONE_ACQUISTO -> { rettificheAcquisti = rettificheAcquisti.subtract(importo); effetto = "Aumenta gli acquisti"; }
                case INTEGRAZIONE_VENDITA -> {
                    rettificheVendite = rettificheVendite.subtract(importo);
                    aggiungiCorrispettivo(corrispettiviPerAliquota, op, importo);
                    effetto = "Aumenta i corrispettivi";
                }
                default -> throw new IllegalStateException("Tipo operazione margine non gestito: " + op.getTipo());
            }
            dettagli.add(new DettaglioOperazioneMargine(op.getId(), op.getAuto().getId(),
                op.getAuto().getTarga(), op.getDocumento().getId(), op.getDocumento().getNumeroDocumento(),
                op.getDataOperazione(), op.getTipo(), importo, op.getAliquotaIva(), effetto));
        }

        BigDecimal margine = vendite.subtract(acquisti).subtract(riparazioni).subtract(accessorie)
            .add(rettificheAcquisti).subtract(rettificheVendite);
        return new RiepilogoPeriodo(vendite, acquisti, riparazioni, accessorie, rettificheAcquisti,
            rettificheVendite, margine, corrispettiviPerAliquota, dettagli);
    }

    private void aggiungiCorrispettivo(Map<BigDecimal, BigDecimal> corrispettivi, OperazioneMargineIva op, BigDecimal importo) {
        if (op.getAliquotaIva() == null || op.getAliquotaIva().signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Ogni vendita e rettifica di vendita deve avere un'aliquota IVA valida per la ripartizione del margine.");
        }
        corrispettivi.merge(op.getAliquotaIva(), importo, BigDecimal::add);
    }

    private void verificaMetodoGlobale(List<OperazioneMargineIva> validate) {
        for (OperazioneMargineIva operazione : validate) {
            if (operazione.getMetodoMargineSnapshot() != MetodoMargine.GLOBALE) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Esistono operazioni validate con metodo diverso dal globale.");
            }
        }
    }

    private void verificaConfigurazione(LocalDate dal, LocalDate al) {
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
        BigDecimal margine, Map<BigDecimal, BigDecimal> corrispettiviPerAliquota,
        List<DettaglioOperazioneMargine> dettagli
    ) {}
}
