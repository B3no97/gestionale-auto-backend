package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.exception.NotFoundException;
import com.example.gestionale_auto.iva.dto.*;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

@Service
@RequiredArgsConstructor
public class CalcoloMargineIvaService {
    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final BigDecimal CENTO = new BigDecimal("100.00");

    private final ConfigurazioneIvaVersioneRepository configurazioni;
    private final OperazioneMargineIvaRepository operazioni;
    private final RegimeIvaVeicoloRepository regimiVeicoli;
    private final CalcoloMargineIvaRepository calcoli;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public List<CalcoloMargineIvaResponse> elenco() {
        return calcoli.findAllByOrderByDataInizioDesc().stream().map(this::risposta).toList();
    }

    @Transactional(readOnly = true)
    public CalcoloMargineIvaResponse dettaglio(Long id) {
        return calcoli.findWithRowsById(id).map(this::risposta)
            .orElseThrow(() -> new NotFoundException("Calcolo del margine non trovato: " + id));
    }

    @Transactional
    public CalcoloMargineIvaResponse creaBozza(CalcoloMargineIvaRequest request) {
        ConfigurazioneIvaVersione configurazione = configurazioni
            .findFirstByValidaDalLessThanEqualOrderByValidaDalDesc(request.dal())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                "Non esiste una configurazione IVA confermata con decorrenza applicabile al periodo."));
        validaConfigurazione(configurazione, request.dal(), request.al());
        validaPeriodo(configurazione.getPeriodicita(), request.dal(), request.al());

        if (calcoli.findByDataInizioAndDataFine(request.dal(), request.al()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Esiste già un calcolo del margine per il periodo indicato.");
        }

        MetodoMargine metodo = configurazione.getMetodoMargine();
        BigDecimal margineNegativoPregresso = determinaMargineNegativoPregresso(request, metodo);
        List<OperazioneMargineIva> selezionate = selezionaOperazioni(request.dal(), request.al(), metodo);
        verificaClassificazioni(selezionate, metodo);

        CalcoloMargineIva calcolo = new CalcoloMargineIva();
        calcolo.setDataInizio(request.dal());
        calcolo.setDataFine(request.al());
        calcolo.setMetodoMargine(metodo);
        BigDecimal aliquota = NormativaIvaService.aliquotaMargine(request.dal());
        calcolo.setAliquotaIva(aliquota);
        calcolo.setMargineNegativoPregresso(margineNegativoPregresso);
        calcolo.setRiferimentoNormativo(NormativaIvaService.riferimentoRegimeMargine(request.dal()));
        calcolo.setNoteApertura(request.motivoSaldoIniziale());
        calcolo.setCreatoDa(utenteCorrente());

        if (metodo == MetodoMargine.GLOBALE) {
            calcolaGlobale(calcolo, selezionate, aliquota);
        } else {
            calcolaAnalitico(calcolo, selezionate, aliquota);
        }
        calcolo.setSnapshotOperazioni(snapshot(selezionate));
        calcolo.setOperazioni(new HashSet<>(selezionate));
        return risposta(calcoli.save(calcolo));
    }

    @Transactional
    public CalcoloMargineIvaResponse conferma(Long id) {
        CalcoloMargineIva calcolo = calcoli.findWithRowsById(id)
            .orElseThrow(() -> new NotFoundException("Calcolo del margine non trovato: " + id));
        if (calcolo.getStato() != StatoCalcoloMargineIva.BOZZA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo un calcolo in bozza può essere confermato.");
        }
        ConfigurazioneIvaVersione configurazione = configurazioni
            .findFirstByValidaDalLessThanEqualOrderByValidaDalDesc(calcolo.getDataInizio())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                "Configurazione IVA storica non disponibile per il periodo del calcolo."));
        validaConfigurazione(configurazione, calcolo.getDataInizio(), calcolo.getDataFine());
        validaPeriodo(configurazione.getPeriodicita(), calcolo.getDataInizio(), calcolo.getDataFine());
        if (configurazione.getMetodoMargine() != calcolo.getMetodoMargine()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Il metodo del margine aziendale è cambiato dopo la creazione della bozza. Rigenerare il calcolo.");
        }
        List<OperazioneMargineIva> selezionate = selezionaOperazioni(
            calcolo.getDataInizio(), calcolo.getDataFine(), calcolo.getMetodoMargine());
        verificaClassificazioni(selezionate, calcolo.getMetodoMargine());
        verificaRiportoPrimaConferma(calcolo);
        if (!Objects.equals(calcolo.getSnapshotOperazioni(), snapshot(selezionate))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Le operazioni del margine sono cambiate dopo l'anteprima. Rigenerare il calcolo prima di confermare.");
        }
        calcolo.setStato(StatoCalcoloMargineIva.CONFERMATO);
        calcolo.setConfermatoDa(utenteCorrente());
        calcolo.setConfermatoIl(java.time.Instant.now());
        return risposta(calcoli.save(calcolo));
    }

    @Transactional
    public CalcoloMargineIvaResponse storna(Long id, String motivo) {
        CalcoloMargineIva calcolo = calcoli.findWithRowsById(id)
            .orElseThrow(() -> new NotFoundException("Calcolo del margine non trovato: " + id));
        if (calcolo.getStato() == StatoCalcoloMargineIva.STORNATO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Il calcolo risulta già stornato.");
        }
        if (motivo == null || motivo.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Indicare il motivo dello storno.");
        }
        if (calcolo.getMetodoMargine() == MetodoMargine.GLOBALE
                && (calcoli.existsByDataInizioAfterAndStato(calcolo.getDataInizio(), StatoCalcoloMargineIva.BOZZA)
                    || calcoli.existsByDataInizioAfterAndStato(calcolo.getDataInizio(), StatoCalcoloMargineIva.CONFERMATO))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Stornare prima i calcoli globali successivi, in ordine cronologico inverso.");
        }
        calcolo.setStato(StatoCalcoloMargineIva.STORNATO);
        calcolo.setStornatoDa(utenteCorrente());
        calcolo.setStornatoIl(java.time.Instant.now());
        calcolo.setMotivoStorno(motivo);
        return risposta(calcoli.save(calcolo));
    }

    private void verificaRiportoPrimaConferma(CalcoloMargineIva calcolo) {
        if (calcolo.getMetodoMargine() == MetodoMargine.ANALITICO) {
            if (calcolo.getMargineNegativoPregresso().signum() != 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Un calcolo analitico non può avere un margine negativo pregresso.");
            }
            return;
        }
        if (calcoli.existsByDataFineBeforeAndStato(calcolo.getDataInizio(), StatoCalcoloMargineIva.BOZZA)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Esiste un calcolo globale precedente ancora in bozza.");
        }
        var precedente = calcoli.findFirstByDataFineBeforeAndStatoOrderByDataFineDesc(
            calcolo.getDataInizio(), StatoCalcoloMargineIva.CONFERMATO);
        if (precedente.isPresent()) {
            CalcoloMargineIva ultimo = precedente.get();
            if (!ultimo.getDataFine().plusDays(1).equals(calcolo.getDataInizio())
                    || ultimo.getMetodoMargine() != MetodoMargine.GLOBALE
                    || ultimo.getMargineNegativoRiportabile().compareTo(calcolo.getMargineNegativoPregresso()) != 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Il riporto negativo non coincide più con il periodo globale precedente. Rigenerare la bozza.");
            }
        } else if (calcolo.getNoteApertura() == null || calcolo.getNoteApertura().isBlank()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Manca la motivazione del saldo iniziale del primo calcolo globale.");
        }
    }

    private void validaConfigurazione(ConfigurazioneIvaVersione c, LocalDate dal, LocalDate al) {
        if ((c.getRegimeFiscale() != ConfigurazioneIva.RegimeFiscale.MARGINE
                    && c.getRegimeFiscale() != ConfigurazioneIva.RegimeFiscale.MISTO)
                || (c.getMetodoMargine() != MetodoMargine.GLOBALE
                    && c.getMetodoMargine() != MetodoMargine.ANALITICO)
                || c.getValidaDal() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Per calcolare il margine occorre una configurazione aziendale confermata, con regime e metodo espliciti.");
        }
        if (al.isAfter(dal) && configurazioni.existsByValidaDalBetween(dal.plusDays(1), al)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Il periodo attraversa una variazione della configurazione fiscale. La decorrenza deve essere allineata a un periodo IVA.");
        }
        if (c.getMetodoMargine() == MetodoMargine.ANALITICO
                && (c.getDataOpzioneMetodo() == null || c.getDataOpzioneMetodo().isAfter(dal)
                    || c.getRiferimentoOpzioneMetodo() == null || c.getRiferimentoOpzioneMetodo().isBlank())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Il metodo analitico richiede gli estremi documentali dell'opzione.");
        }
        if (dal.isBefore(c.getValidaDal()) || al.isBefore(dal)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Il periodo richiesto precede la decorrenza della configurazione fiscale o ha date non valide.");
        }
    }

    private void validaPeriodo(PeriodicitaIva periodicita, LocalDate dal, LocalDate al) {
        if (periodicita == PeriodicitaIva.MENSILE) {
            YearMonth mese = YearMonth.from(dal);
            if (!dal.equals(mese.atDay(1)) || !al.equals(mese.atEndOfMonth())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Con liquidazione mensile il calcolo del margine deve coprire un mese solare completo.");
            }
        } else if (periodicita == PeriodicitaIva.TRIMESTRALE) {
            int meseInizio = dal.getMonthValue();
            if (dal.getDayOfMonth() != 1 || !List.of(1, 4, 7, 10).contains(meseInizio)
                    || !al.equals(YearMonth.from(dal.plusMonths(2)).atEndOfMonth())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Con liquidazione trimestrale il calcolo deve coprire un trimestre solare completo.");
            }
        } else {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La periodicità IVA deve essere confermata.");
        }
    }

    private BigDecimal determinaMargineNegativoPregresso(CalcoloMargineIvaRequest request, MetodoMargine metodo) {
        if (metodo == MetodoMargine.ANALITICO) {
            var ultimoCalcolo = calcoli.findFirstByDataFineBeforeAndStatoOrderByDataFineDesc(
                request.dal(), StatoCalcoloMargineIva.CONFERMATO);
            if (ultimoCalcolo.isPresent()
                    && ultimoCalcolo.get().getMetodoMargine() == MetodoMargine.GLOBALE
                    && ultimoCalcolo.get().getMargineNegativoRiportabile().signum() > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Esiste un margine negativo riportabile da un precedente calcolo globale. Verificare il passaggio al metodo analitico prima di procedere.");
            }
            if (request.margineNegativoIniziale() != null && request.margineNegativoIniziale().signum() != 0) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Il metodo analitico non consente il riporto del margine negativo tra veicoli o periodi.");
            }
            return ZERO;
        }
        if (request.margineNegativoIniziale() != null && request.margineNegativoIniziale().scale() > 2) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Il margine negativo iniziale deve avere al massimo due decimali.");
        }
        if (calcoli.existsByDataFineBeforeAndStato(request.dal(), StatoCalcoloMargineIva.BOZZA)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Esiste un calcolo globale precedente ancora in bozza. Confermarlo o verificarlo prima di proseguire.");
        }
        if (calcoli.existsByDataInizioAfterAndStato(request.dal(), StatoCalcoloMargineIva.BOZZA)
                || calcoli.existsByDataInizioAfterAndStato(request.dal(), StatoCalcoloMargineIva.CONFERMATO)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Non è possibile inserire un calcolo globale precedente a un periodo già confermato.");
        }
        var precedente = calcoli.findFirstByDataFineBeforeAndStatoOrderByDataFineDesc(
            request.dal(), StatoCalcoloMargineIva.CONFERMATO);
        if (precedente.isPresent()) {
            CalcoloMargineIva ultimo = precedente.get();
            if (!ultimo.getDataFine().plusDays(1).equals(request.dal())
                    || ultimo.getMetodoMargine() != MetodoMargine.GLOBALE) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Manca la continuità dei calcoli globali del margine: completare o verificare il periodo precedente.");
            }
            if (request.margineNegativoIniziale() != null) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Il margine negativo pregresso viene riportato automaticamente dal calcolo globale precedente.");
            }
            return ultimo.getMargineNegativoRiportabile();
        }
        if (request.margineNegativoIniziale() == null || request.motivoSaldoIniziale() == null
                || request.motivoSaldoIniziale().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Per il primo calcolo globale indicare il margine negativo iniziale (anche zero) e la fonte della verifica storica.");
        }
        return request.margineNegativoIniziale();
    }

    private List<OperazioneMargineIva> selezionaOperazioni(LocalDate dal, LocalDate al, MetodoMargine metodo) {
        List<OperazioneMargineIva> finoAl = operazioni.findAllByDataOperazioneLessThanEqualOrderByDataOperazioneAscIdAsc(al);
        List<OperazioneMargineIva> valide = finoAl.stream()
            .filter(o -> o.getStato() == StatoOperazioneMargineIva.VALIDATA)
            .toList();
        List<OperazioneMargineIva> nonVerificate = finoAl.stream()
            .filter(o -> o.getStato() == StatoOperazioneMargineIva.DA_VERIFICARE)
            .toList();

        if (metodo == MetodoMargine.GLOBALE) {
            if (!nonVerificate.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Esistono operazioni del margine non verificate fino alla fine del periodo. Completarne la revisione prima del calcolo globale.");
            }
            return valide.stream()
                .filter(o -> !o.getDataOperazione().isBefore(dal) && !o.getDataOperazione().isAfter(al))
                .toList();
        }

        List<OperazioneMargineIva> venditePeriodo = valide.stream()
            .filter(o -> o.getTipo() == TipoOperazioneMargineIva.VENDITA
                && !o.getDataOperazione().isBefore(dal) && !o.getDataOperazione().isAfter(al))
            .toList();
        Set<Long> autoVendute = new HashSet<>();
        for (OperazioneMargineIva vendita : venditePeriodo) {
            if (!autoVendute.add(vendita.getAuto().getId())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Il metodo analitico richiede una sola operazione di vendita per veicolo nel periodo.");
            }
        }
        if (finoAl.stream().anyMatch(o -> o.getStato() == StatoOperazioneMargineIva.DA_VERIFICARE
                && o.getTipo() == TipoOperazioneMargineIva.VENDITA
                && !o.getDataOperazione().isBefore(dal) && !o.getDataOperazione().isAfter(al))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Sono presenti vendite non verificate nel periodo.");
        }
        if (autoVendute.isEmpty()) return List.of();

        Map<Long, LocalDate> dateVendita = new HashMap<>();
        venditePeriodo.forEach(v -> dateVendita.put(v.getAuto().getId(), v.getDataOperazione()));
        for (OperazioneMargineIva nonVerificata : nonVerificate) {
            LocalDate dataVendita = dateVendita.get(nonVerificata.getAuto().getId());
            if (dataVendita != null && !nonVerificata.getDataOperazione().isAfter(dataVendita)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Il veicolo " + nonVerificata.getAuto().getTarga()
                        + " ha operazioni non verificate: completare la revisione prima del calcolo analitico.");
            }
        }
        return valide.stream()
            .filter(o -> autoVendute.contains(o.getAuto().getId()))
            .filter(o -> !o.getDataOperazione().isAfter(dateVendita.get(o.getAuto().getId())))
            .toList();
    }

    private void verificaClassificazioni(List<OperazioneMargineIva> selezionate, MetodoMargine metodo) {
        Set<Long> veicoli = new HashSet<>();
        for (OperazioneMargineIva operazione : selezionate) {
            if (operazione.getTipo() == TipoOperazioneMargineIva.SPESA_ACCESSORIA_ACQUISTO
                    && ((operazione.getRiferimentoRiga() == null || operazione.getRiferimentoRiga().isBlank())
                        && (operazione.getNote() == null || operazione.getNote().isBlank()))) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "La spesa accessoria del veicolo " + operazione.getAuto().getTarga()
                        + " non contiene una descrizione dell'inerenza all'acquisto/riattamento.");
            }
            if (operazione.getMetodoMargineSnapshot() != metodo) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Il metodo salvato sull'operazione non coincide con il metodo aziendale confermato. Verificare la classificazione.");
            }
            veicoli.add(operazione.getAuto().getId());
        }
        for (Long autoId : veicoli) {
            RegimeIvaVeicolo regime = regimiVeicoli.findByAutoId(autoId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Classificazione IVA mancante per il veicolo " + autoId));
            if (regime.getStatoVerifica() != StatoVerificaIva.VALIDATO
                    || regime.getTrattamento() != TrattamentoIva.REGIME_MARGINE
                    || regime.getMetodoMargine() != metodo) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Classificazione fiscale non coerente per il veicolo " + autoId);
            }
        }
    }

    private void calcolaGlobale(CalcoloMargineIva calcolo, List<OperazioneMargineIva> selezionate, BigDecimal aliquota) {
        Totali totali = new Totali();
        Map<Long, Totali> perVeicolo = new TreeMap<>();
        Map<Long, AutoSnapshot> anagrafiche = new HashMap<>();
        for (OperazioneMargineIva operazione : selezionate) {
            applicaOperazione(totali, operazione);
            Totali totaliVeicolo = perVeicolo.computeIfAbsent(operazione.getAuto().getId(), id -> new Totali());
            applicaOperazione(totaliVeicolo, operazione);
            anagrafiche.put(operazione.getAuto().getId(), new AutoSnapshot(
                operazione.getAuto().getId(), operazione.getAuto().getTarga(),
                operazione.getAuto().getMarca() + " " + operazione.getAuto().getModello()));
        }
        BigDecimal marginePeriodo = totali.margine();
        BigDecimal margineNetto = marginePeriodo.subtract(calcolo.getMargineNegativoPregresso());
        BigDecimal margineImponibileLordo = positivo(margineNetto);
        ImportiIva importi = calcolaImposta(margineImponibileLordo, aliquota);

        calcolo.setTotaleAcquisti(totali.acquisti);
        calcolo.setTotaleVendite(totali.vendite);
        calcolo.setTotaleRiparazioni(totali.riparazioni);
        calcolo.setTotaleSpeseAccessorie(totali.speseAccessorie);
        calcolo.setRettificheAcquisti(totali.rettificheAcquisti);
        calcolo.setRettificheVendite(totali.rettificheVendite);
        calcolo.setMarginePeriodo(marginePeriodo);
        calcolo.setMargineImponibileLordo(margineImponibileLordo);
        calcolo.setImponibile(importi.imponibile);
        calcolo.setImposta(importi.imposta);
        calcolo.setMargineNegativoRiportabile(margineNetto.signum() < 0 ? margineNetto.abs() : ZERO);

        perVeicolo.forEach((autoId, t) -> {
            AutoSnapshot auto = anagrafiche.get(autoId);
            CalcoloMargineIvaRiga riga = nuovaRiga(auto, t, ZERO, ZERO);
            calcolo.aggiungiRiga(riga);
        });
    }

    private void calcolaAnalitico(CalcoloMargineIva calcolo, List<OperazioneMargineIva> selezionate, BigDecimal aliquota) {
        Map<Long, List<OperazioneMargineIva>> perVeicolo = new TreeMap<>();
        selezionate.forEach(o -> perVeicolo.computeIfAbsent(o.getAuto().getId(), id -> new ArrayList<>()).add(o));

        Totali riepilogo = new Totali();
        BigDecimal margineTotale = ZERO;
        BigDecimal margineImponibileLordo = ZERO;
        BigDecimal imponibileTotale = ZERO;
        BigDecimal impostaTotale = ZERO;

        for (Map.Entry<Long, List<OperazioneMargineIva>> entry : perVeicolo.entrySet()) {
            List<OperazioneMargineIva> movimenti = entry.getValue();
            OperazioneMargineIva vendita = movimenti.stream()
                .filter(o -> o.getTipo() == TipoOperazioneMargineIva.VENDITA)
                .max(Comparator.comparing(OperazioneMargineIva::getDataOperazione))
                .orElseThrow();
            Totali totali = new Totali();
            movimenti.stream().filter(o -> !o.getDataOperazione().isAfter(vendita.getDataOperazione()))
                .forEach(o -> applicaOperazione(totali, o));
            long numeroAcquisti = movimenti.stream().filter(o -> o.getTipo() == TipoOperazioneMargineIva.ACQUISTO).count();
            if (numeroAcquisti != 1 || totali.acquisti.signum() <= 0) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Il metodo analitico richiede un solo prezzo di acquisto validato per il veicolo " + vendita.getAuto().getTarga());
            }
            BigDecimal margine = totali.margine();
            BigDecimal lordoImponibile = positivo(margine);
            ImportiIva importi = calcolaImposta(lordoImponibile, aliquota);
            riepilogo.somma(totali);
            margineTotale = margineTotale.add(margine);
            margineImponibileLordo = margineImponibileLordo.add(lordoImponibile);
            imponibileTotale = imponibileTotale.add(importi.imponibile);
            impostaTotale = impostaTotale.add(importi.imposta);
            CalcoloMargineIvaRiga riga = nuovaRiga(new AutoSnapshot(
                vendita.getAuto().getId(), vendita.getAuto().getTarga(),
                vendita.getAuto().getMarca() + " " + vendita.getAuto().getModello()),
                totali, importi.imponibile, importi.imposta);
            riga.setMargineLordo(margine);
            calcolo.aggiungiRiga(riga);
        }

        calcolo.setTotaleAcquisti(riepilogo.acquisti);
        calcolo.setTotaleVendite(riepilogo.vendite);
        calcolo.setTotaleRiparazioni(riepilogo.riparazioni);
        calcolo.setTotaleSpeseAccessorie(riepilogo.speseAccessorie);
        calcolo.setRettificheAcquisti(riepilogo.rettificheAcquisti);
        calcolo.setRettificheVendite(riepilogo.rettificheVendite);
        calcolo.setMarginePeriodo(margineTotale);
        calcolo.setMargineImponibileLordo(margineImponibileLordo);
        calcolo.setImponibile(imponibileTotale);
        calcolo.setImposta(impostaTotale);
        calcolo.setMargineNegativoRiportabile(ZERO);
    }

    private void applicaOperazione(Totali t, OperazioneMargineIva o) {
        BigDecimal importo = o.getImportoLordo();
        switch (o.getTipo()) {
            case ACQUISTO -> t.acquisti = t.acquisti.add(importo);
            case VENDITA -> t.vendite = t.vendite.add(importo);
            case RIPARAZIONE -> t.riparazioni = t.riparazioni.add(importo);
            case SPESA_ACCESSORIA_ACQUISTO -> t.speseAccessorie = t.speseAccessorie.add(importo);
            case SPESA_ACCESSORIA -> throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Riclassificare la vecchia spesa accessoria: solo i costi inerenti all'acquisto o al riattamento entrano nel margine.");
            case RETTIFICA_ACQUISTO -> t.rettificheAcquisti = t.rettificheAcquisti.add(
                o.getDocumento().getTipo() == DocumentoAmministrativo.Tipo.NOTA_CREDITO ? importo.negate() : importo);
            case RETTIFICA_VENDITA -> t.rettificheVendite = t.rettificheVendite.add(
                o.getDocumento().getTipo() == DocumentoAmministrativo.Tipo.NOTA_CREDITO ? importo.negate() : importo);
        }
    }

    private CalcoloMargineIvaRiga nuovaRiga(AutoSnapshot auto, Totali t, BigDecimal imponibile, BigDecimal imposta) {
        CalcoloMargineIvaRiga riga = new CalcoloMargineIvaRiga();
        riga.setAutoId(auto.id);
        riga.setTargaSnapshot(auto.targa);
        riga.setVeicoloSnapshot(auto.veicolo);
        riga.setTotaleAcquisti(t.acquisti);
        riga.setTotaleVendite(t.vendite);
        riga.setTotaleRiparazioni(t.riparazioni);
        riga.setTotaleSpeseAccessorie(t.speseAccessorie);
        riga.setRettificheAcquisti(t.rettificheAcquisti);
        riga.setRettificheVendite(t.rettificheVendite);
        riga.setMargineLordo(t.margine());
        riga.setImponibile(imponibile);
        riga.setImposta(imposta);
        return riga;
    }

    private ImportiIva calcolaImposta(BigDecimal margineLordo, BigDecimal aliquota) {
        if (margineLordo.signum() <= 0) return new ImportiIva(ZERO, ZERO);
        BigDecimal imponibile = margineLordo.multiply(CENTO)
            .divide(CENTO.add(aliquota), 2, RoundingMode.HALF_UP);
        BigDecimal imposta = margineLordo.subtract(imponibile);
        return new ImportiIva(imponibile, imposta);
    }

    private BigDecimal positivo(BigDecimal valore) {
        return valore.signum() > 0 ? valore : ZERO;
    }

    private String snapshot(List<OperazioneMargineIva> selezionate) {
        List<SnapshotOperazione> dati = selezionate.stream()
            .sorted(Comparator.comparing(OperazioneMargineIva::getDataOperazione)
                .thenComparing(OperazioneMargineIva::getId))
            .map(o -> new SnapshotOperazione(o.getId(), o.getAuto().getId(), o.getDocumento().getId(),
                o.getDocumento().getTipo().name(), o.getTipo().name(), o.getDataOperazione().toString(),
                o.getImportoLordo(), o.getStato().name(), o.getMetodoMargineSnapshot() == null
                    ? null : o.getMetodoMargineSnapshot().name(),
                o.getModificataIl() == null ? null : o.getModificataIl().toString()))
            .toList();
        try {
            return objectMapper.writeValueAsString(dati);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Impossibile creare lo snapshot delle operazioni del margine.", e);
        }
    }

    private CalcoloMargineIvaResponse risposta(CalcoloMargineIva c) {
        List<CalcoloMargineIvaRigaResponse> righe = c.getRighe().stream()
            .map(r -> new CalcoloMargineIvaRigaResponse(r.getAutoId(), r.getTargaSnapshot(),
                r.getVeicoloSnapshot(), r.getTotaleAcquisti(), r.getTotaleVendite(),
                r.getTotaleRiparazioni(), r.getTotaleSpeseAccessorie(), r.getRettificheAcquisti(),
                r.getRettificheVendite(), r.getMargineLordo(), r.getImponibile(), r.getImposta()))
            .toList();
        return new CalcoloMargineIvaResponse(c.getId(), c.getDataInizio(), c.getDataFine(),
            c.getMetodoMargine(), c.getStato(), c.getAliquotaIva(), c.getTotaleAcquisti(),
            c.getTotaleVendite(), c.getTotaleRiparazioni(), c.getTotaleSpeseAccessorie(),
            c.getRettificheAcquisti(), c.getRettificheVendite(), c.getMarginePeriodo(),
            c.getMargineNegativoPregresso(), c.getMargineImponibileLordo(), c.getImponibile(),
            c.getImposta(), c.getMargineNegativoRiportabile(), c.getRiferimentoNormativo(),
            c.getNoteApertura(), c.getCreatoDa(), c.getConfermatoDa(), c.getConfermatoIl(),
            c.getStornatoDa(), c.getStornatoIl(), c.getMotivoStorno(),
            c.getOperazioni().stream().map(OperazioneMargineIva::getId).sorted().toList(), righe);
    }

    private String utenteCorrente() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String nome = authentication == null ? null : authentication.getName();
        return nome == null || nome.isBlank() ? "utente-non-identificato" : nome.substring(0, Math.min(nome.length(), 150));
    }

    private record ImportiIva(BigDecimal imponibile, BigDecimal imposta) {}
    private record AutoSnapshot(Long id, String targa, String veicolo) {}
    private record SnapshotOperazione(Long id, Long autoId, Long documentoId, String tipoDocumento,
                                      String tipoOperazione, String data, BigDecimal importo,
                                      String stato, String metodo, String modificataIl) {}

    private static class Totali {
        private BigDecimal acquisti = ZERO;
        private BigDecimal vendite = ZERO;
        private BigDecimal riparazioni = ZERO;
        private BigDecimal speseAccessorie = ZERO;
        private BigDecimal rettificheAcquisti = ZERO;
        private BigDecimal rettificheVendite = ZERO;

        private BigDecimal margine() {
            return vendite.add(rettificheVendite)
                .subtract(acquisti.add(rettificheAcquisti))
                .subtract(riparazioni)
                .subtract(speseAccessorie);
        }

        private void somma(Totali altro) {
            acquisti = acquisti.add(altro.acquisti);
            vendite = vendite.add(altro.vendite);
            riparazioni = riparazioni.add(altro.riparazioni);
            speseAccessorie = speseAccessorie.add(altro.speseAccessorie);
            rettificheAcquisti = rettificheAcquisti.add(altro.rettificheAcquisti);
            rettificheVendite = rettificheVendite.add(altro.rettificheVendite);
        }
    }
}
