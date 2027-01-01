package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.iva.dto.*;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.*;
import com.fasterxml.jackson.core.type.TypeReference;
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
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class GestioneF24AnnualeService {
    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final BigDecimal SOGLIA_DIFFERIMENTO = new BigDecimal("100.00");
    private static final BigDecimal OTTANTOTTO = new BigDecimal("88.00");
    private static final BigDecimal CENTO = new BigDecimal("100.00");

    private final IvaDifferimentoTrimestraleRepository differimenti;
    private final IvaRiconciliazioneAnnualeRepository riconciliazioni;
    private final PropostaF24AnnualeIvaRepository proposte;
    private final MovimentoF24Repository movimenti;
    private final LiquidazionePeriodicaIvaRepository liquidazioni;
    private final ConfigurazioneIvaRepository configurazioni;
    private final ObjectMapper mapper;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private LiquidazioneRettificaIvaRepository rettifiche;

    @Transactional
    public DifferimentoIvaResponse registraDifferimento(Long liquidazioneId) {
        LiquidazionePeriodicaIva liquidazione = liquidazioni.findByIdForUpdate(liquidazioneId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Liquidazione IVA non trovata."));
        if (liquidazione.getStato() != StatoLiquidazionePeriodicaIva.CONFERMATA
                || liquidazione.getPeriodicita() != PeriodicitaIva.TRIMESTRALE)
            throw conflict("Il differimento richiede una liquidazione trimestrale confermata.");
        ConfigurazioneIva config = configurazioni.findById(1L)
            .filter(c -> c.getStato() == StatoConfigurazioneIva.CONFERMATA)
            .orElseThrow(() -> conflict("Configurazione IVA confermata non disponibile."));
        if (config.getRegimeVersamentoTrimestrale() != RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542)
            throw conflict("Il differimento di 100 euro è disponibile solo per il trimestrale per opzione ex art. 7 DPR 542/1999.");
        int quarter = quarter(liquidazione.getDal());
        if (quarter < 1 || quarter > 3 || !periodoTrimestraleEsatto(liquidazione, quarter))
            throw conflict("Il differimento riguarda esclusivamente Q1-Q3 con date trimestrali esatte; Q4 va riconciliato annualmente.");
        // Se il trimestre precedente è già stato liquidato ma il ledger non è stato
        // richiesto, lo materializziamo prima: nessun differimento può saltare Q1/Q2.
        if (quarter > 1) {
            int previousQuarter = quarter - 1;
            LocalDate previousFrom = LocalDate.of(liquidazione.getAl().getYear(),
                (previousQuarter - 1) * 3 + 1, 1);
            LocalDate previousTo = LocalDate.of(liquidazione.getAl().getYear(), previousQuarter * 3, 1)
                .withDayOfMonth(LocalDate.of(liquidazione.getAl().getYear(), previousQuarter * 3, 1).lengthOfMonth());
            LiquidazionePeriodicaIva previousCandidate = liquidazioni
                .findAllByDalBetweenOrderByDalAsc(previousFrom, previousTo).stream()
                .filter(p -> p.getDal().equals(previousFrom) && p.getAl().equals(previousTo)
                    && p.getPeriodicita() == PeriodicitaIva.TRIMESTRALE
                    && p.getStato() == StatoLiquidazionePeriodicaIva.CONFERMATA)
                .findFirst().orElseThrow(() -> conflict(
                    "Differimento bloccato: liquidazione Q" + previousQuarter + "/" + liquidazione.getAl().getYear()
                        + " mancante o non confermata; non è consentito saltare un trimestre."));
            // Lock immediate predecessor so carry-forward and ASSORBITO transition are serialized.
            LiquidazionePeriodicaIva previousLiquidation = liquidazioni.findByIdForUpdate(previousCandidate.getId())
                .filter(p -> p.getDal().equals(previousFrom) && p.getAl().equals(previousTo)
                    && p.getPeriodicita() == PeriodicitaIva.TRIMESTRALE
                    && p.getStato() == StatoLiquidazionePeriodicaIva.CONFERMATA)
                .orElseThrow(() -> conflict("Liquidazione del trimestre precedente modificata durante il differimento."));
            if (differimenti.findByLiquidazioneId(previousLiquidation.getId()).isEmpty())
                registraDifferimento(previousLiquidation.getId());
            IvaDifferimentoTrimestrale previousLedger = differimenti
                .findByLiquidazioneId(previousLiquidation.getId())
                .orElseThrow(() -> conflict("Ledger del trimestre precedente non materializzato."));
            if ("PAGAMENTO_PARZIALE_DA_RICONCILIARE".equals(previousLedger.getStato()))
                throw conflict("Differimento bloccato: il pagamento parziale del trimestre precedente richiede riconciliazione manuale.");
        }
        var existing = differimenti.findByLiquidazioneId(liquidazioneId);
        BigDecimal current = importoEffettivo(liquidazione);
        String snapshotHash = hash(snapshotEffettivo(liquidazione));
        if (existing.isPresent()) {
            IvaDifferimentoTrimestrale value = existing.get();
            if (!snapshotHash.equals(value.getHashSnapshot()))
                throw conflict("La liquidazione è stata rettificata dopo la creazione del ledger differimento: serve una rettifica/revisione auditata del ledger.");
            return rispostaDifferimento(value);
        }

        IvaDifferimentoTrimestrale previous = quarter == 1 ? null
            : differimenti.findTopByAnnoAndTrimestreLessThanAndStatoOrderByTrimestreDesc(
                liquidazione.getAl().getYear(), quarter, "DIFFERITO").orElse(null);
        if (previous != null && previous.getTrimestre() != quarter - 1)
            throw conflict("Esiste un differimento trimestrale non contiguo: riconciliazione manuale richiesta.");

        BigDecimal carry = previous == null ? ZERO : previous.getImportoAggregato();
        BigDecimal aggregated = carry.add(current).setScale(2, RoundingMode.HALF_UP);
        String code = codiceTrimestre(quarter);
        BigDecimal paid = sommaVersamenti(code, liquidazione.getAl().getYear());
        verificaVersamentoNonNegativo(paid, code);
        BigDecimal expectedPaid = aggregated.add(aggregated.multiply(new BigDecimal("0.01"))
            .setScale(2, RoundingMode.HALF_UP));
        if (paid.compareTo(expectedPaid) > 0)
            throw conflict("Versamenti F24 del codice " + code + " superiori all'importo aggregato più interessi.");
        String state;
        LocalDate dueDate = null;
        BigDecimal due = ZERO;
        if (aggregated.signum() <= 0) {
            state = "NESSUN_DEBITO";
        } else if (paid.compareTo(expectedPaid) == 0) {
            state = "PAGATO";
        } else if (paid.signum() > 0) {
            // Non si ricalcola automaticamente un residuo da un F24 parziale:
            // potrebbe contenere interessi o compensazioni non separabili.
            state = "PAGAMENTO_PARZIALE_DA_RICONCILIARE";
        } else if (aggregated.compareTo(SOGLIA_DIFFERIMENTO) <= 0 && quarter < 3) {
            state = "DIFFERITO";
        } else {
            state = "DA_VERSARE";
            due = aggregated;
            dueDate = quarter == 3 && aggregated.compareTo(SOGLIA_DIFFERIMENTO) <= 0
                ? ScadenzeF24.prossimoGiornoLavorativo(LocalDate.of(liquidazione.getAl().getYear(), 11, 16))
                : scadenzaQuarter(quarter, liquidazione.getAl().getYear());
        }

        List<Long> origins = new ArrayList<>();
        if (previous != null) {
            origins.addAll(origini(previous));
        }
        origins.add(liquidazioneId);
        IvaDifferimentoTrimestrale value = new IvaDifferimentoTrimestrale();
        value.setLiquidazione(liquidazione);
        value.setAnno(liquidazione.getAl().getYear());
        value.setTrimestre(quarter);
        value.setImportoPeriodo(current);
        value.setImportoRiportato(carry);
        value.setImportoAggregato(aggregated);
        value.setImportoDaVersare(due);
        value.setStato(state);
        value.setCodiceTributo(state.equals("DA_VERSARE") ? code : null);
        value.setScadenza(dueDate);
        value.setLiquidazioniOrigineJson(write(origins));
        value.setHashSnapshot(hash(snapshotHash + "|" + origins + "|" + aggregated.toPlainString()));
        value.setCreatoDa(utenteCorrente());
        if (previous != null) {
            previous.setStato("ASSORBITO");
            previous.setLiquidazioneRiscossione(liquidazione);
            differimenti.save(previous);
        }
        return rispostaDifferimento(differimenti.save(value));
    }

    @Transactional
    public RiconciliazioneAnnualeIvaResponse confermaRiconciliazioneAnnuale(
            ConfermaRiconciliazioneAnnualeIvaRequest request) {
        var existing = riconciliazioni.findByAnno(request.anno());
        if (existing.isPresent()) {
            IvaRiconciliazioneAnnuale value = existing.get();
            if (value.getHashDichiarazione().equalsIgnoreCase(request.hashDichiarazione())
                    && "CONFERMATA".equals(value.getStato()))
                return rispostaAnnuale(value);
            throw conflict("Esiste già una riconciliazione annuale per l'anno indicato; non è consentita sovrascrittura. Serve una rettifica append-only.");
        }
        ConfigurazioneIva config = configurazioni.findById(1L)
            .filter(c -> c.getStato() == StatoConfigurazioneIva.CONFERMATA
                && c.getPeriodicita() == PeriodicitaIva.TRIMESTRALE)
            .orElseThrow(() -> conflict("Riconciliazione annuale automatica disponibile solo con configurazione IVA trimestrale confermata."));
        RegimeVersamentoTrimestrale regime = config.getRegimeVersamentoTrimestrale();
        if (regime == null) throw conflict("Regime trimestrale non configurato: riconciliazione annuale bloccata.");
        verificaLiquidazioniAnnualiComplete(request.anno(), regime);
        BigDecimal declaredInterest = request.interessiDichiarazione();
        if (regime == RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542 && declaredInterest == null)
            throw conflict("Per il trimestrale per opzione indicare separatamente gli interessi 1% della dichiarazione annuale (VL36).");
        if (regime == RegimeVersamentoTrimestrale.SPECIALE_ART74_COMMA4
                && declaredInterest != null && declaredInterest.signum() != 0)
            throw conflict("Il regime trimestrale speciale art. 74 non deve indicare interessi 1% annuali.");
        if (declaredInterest != null && declaredInterest.compareTo(request.saldoDichiarazione()) > 0)
            throw conflict("Interessi annuali dichiarati superiori al saldo della dichiarazione.");
        BigDecimal actualAdvance = sommaVersamenti("6035", request.anno());
        BigDecimal actualPeriodic = sommaVersamentiPeriodici(request.anno());
        verificaVersamentoNonNegativo(actualAdvance, "6035");
        verificaVersamentoNonNegativo(actualPeriodic, "versamenti periodici");
        if (actualAdvance.compareTo(request.accontoDichiarato()) != 0)
            throw conflict("Acconto 6035 dichiarato non coincide con i movimenti F24 validati.");
        if (actualPeriodic.compareTo(request.versamentiPeriodiciDichiarati()) != 0)
            throw conflict("Versamenti periodici dichiarati non coincidono con i movimenti F24 validati 6031/6032/6033/6034.");
        BigDecimal alreadyPaid6099 = sommaVersamenti("6099", request.anno());
        if (alreadyPaid6099.compareTo(request.saldoDichiarazione()) > 0)
            throw conflict("I versamenti 6099 validati superano il saldo a debito della dichiarazione annuale.");
        IvaRiconciliazioneAnnuale value = new IvaRiconciliazioneAnnuale();
        value.setAnno(request.anno());
        value.setSaldoDichiarazione(request.saldoDichiarazione().setScale(2, RoundingMode.UNNECESSARY));
        value.setInteressiDichiarazione(declaredInterest == null ? ZERO
            : declaredInterest.setScale(2, RoundingMode.UNNECESSARY));
        value.setAccontoDichiarato(request.accontoDichiarato().setScale(2, RoundingMode.UNNECESSARY));
        value.setVersamentiPeriodiciDichiarati(request.versamentiPeriodiciDichiarati().setScale(2, RoundingMode.UNNECESSARY));
        value.setRiferimentoDichiarazione(request.riferimentoDichiarazione().trim());
        value.setHashDichiarazione(request.hashDichiarazione().toLowerCase());
        value.setStato("CONFERMATA");
        value.setMotivoConferma(request.motivo().trim());
        value.setConfermataDa(utenteCorrente());
        value.setConfermataIl(java.time.Instant.now());
        value.setCreataDa(utenteCorrente());
        try {
            return rispostaAnnuale(riconciliazioni.saveAndFlush(value));
        } catch (org.springframework.dao.DataIntegrityViolationException duplicate) {
            throw conflict("Concorrenza sulla riconciliazione annuale: esiste già una registrazione per l'anno.");
        }
    }

    @Transactional
    public PropostaF24AnnualeIvaResponse generaPropostaSaldoAnnuale(Integer anno) {
        IvaRiconciliazioneAnnuale annual = riconciliazioni.findByAnno(anno)
            .filter(v -> "CONFERMATA".equals(v.getStato()))
            .orElseThrow(() -> conflict("Saldo 6099 bloccato: manca la riconciliazione annuale confermata."));
        BigDecimal paid = sommaVersamenti("6099", anno);
        verificaVersamentoNonNegativo(paid, "6099");
        if (paid.compareTo(annual.getSaldoDichiarazione()) > 0)
            throw conflict("Versamenti 6099 già effettuati superiori al saldo annuale dichiarato.");
        BigDecimal remaining = annual.getSaldoDichiarazione().subtract(paid).setScale(2, RoundingMode.HALF_UP);
        if (remaining.signum() <= 0) throw conflict("Saldo annuale 6099 già interamente versato o a credito.");
        String key = "IVA-6099-" + anno + "-" + annual.getHashDichiarazione() + "-" + remaining.toPlainString();
        var existing = proposte.findByChiaveIdempotenza(key);
        if (existing.isPresent()) return rispostaProposta(existing.get());
        PropostaF24AnnualeIva value = new PropostaF24AnnualeIva();
        value.setRiconciliazione(annual);
        value.setAnnoRiferimento(anno);
        value.setAnnoBaseCalcolo(anno);
        value.setCodiceTributo("6099");
        value.setMetodoCalcolo("DICHIARAZIONE");
        value.setBaseCalcolo(annual.getSaldoDichiarazione());
        value.setPercentualeCalcolo(CENTO);
        value.setImportoProposto(remaining);
        value.setImportoGiaVersato(paid);
        value.setRiferimentoProva(annual.getRiferimentoDichiarazione());
        value.setHashProva(annual.getHashDichiarazione());
        value.setChiaveIdempotenza(key);
        value.setScadenza(ScadenzeF24.prossimoGiornoLavorativo(LocalDate.of(anno + 1, 3, 16)));
        try {
            return rispostaProposta(proposte.saveAndFlush(value));
        } catch (org.springframework.dao.DataIntegrityViolationException duplicate) {
            throw conflict("Concorrenza sulla proposta F24 6099: esiste già una proposta idempotente.");
        }
    }

    @Transactional
    public PropostaF24AnnualeIvaResponse generaPropostaAcconto(PropostaAccontoIvaRequest request) {
        ConfigurazioneIva config = configurazioni.findById(1L)
            .filter(c -> c.getStato() == StatoConfigurazioneIva.CONFERMATA
                && c.getPeriodicita() == PeriodicitaIva.TRIMESTRALE)
            .orElseThrow(() -> conflict("Acconto 6035 automatico disponibile solo con configurazione IVA trimestrale confermata."));
        RegimeVersamentoTrimestrale regime = config.getRegimeVersamentoTrimestrale();
        if (regime == null) throw conflict("Regime di versamento trimestrale non configurato: 6035 bloccato.");
        String method = request.metodoCalcolo().trim().toUpperCase();
        BigDecimal expectedBase = null;
        Integer baseYear = request.annoRiferimento();
        if ("STORICO".equals(method)) {
            baseYear = request.annoRiferimento() - 1;
            if (regime == RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542) {
                IvaRiconciliazioneAnnuale prior = riconciliazioni.findByAnno(baseYear)
                    .filter(v -> "CONFERMATA".equals(v.getStato()))
                    .orElseThrow(() -> conflict("Metodo storico 6035: manca la riconciliazione annuale confermata dell'anno precedente."));
                if (prior.getInteressiDichiarazione() == null)
                    throw conflict("Metodo storico 6035: interessi 1% annuali non riconciliati separatamente.");
                expectedBase = prior.getSaldoDichiarazione().subtract(prior.getInteressiDichiarazione())
                    .add(prior.getAccontoDichiarato());
                if (!request.hashProva().equalsIgnoreCase(prior.getHashDichiarazione()))
                    throw conflict("Hash prova metodo storico non coincide con la dichiarazione annuale dell'anno precedente.");
            } else if (regime == RegimeVersamentoTrimestrale.SPECIALE_ART74_COMMA4) {
                final Integer historicalYear = baseYear;
                LiquidazionePeriodicaIva q4 = liquidazioni.findAllByDalBetweenOrderByDalAsc(
                    LocalDate.of(historicalYear, 10, 1), LocalDate.of(historicalYear, 12, 31)).stream()
                    .filter(l -> l.getDal().equals(LocalDate.of(historicalYear, 10, 1))
                        && l.getAl().equals(LocalDate.of(historicalYear, 12, 31))
                        && l.getStato() == StatoLiquidazionePeriodicaIva.CONFERMATA)
                    .findFirst().orElseThrow(() -> conflict("Metodo storico 6035 art. 74: manca la liquidazione Q4 dell'anno precedente confermata."));
                expectedBase = q4.getImportoDaVersare();
                if (!request.hashProva().equalsIgnoreCase(hash(q4.getDatiSnapshot())))
                    throw conflict("Hash prova metodo storico non coincide con lo snapshot della liquidazione Q4 precedente.");
            }
            if (expectedBase.compareTo(request.baseCalcolo()) != 0)
                throw conflict("Base del metodo storico 6035 non coincide con la fonte fiscale verificata.");
        }
        BigDecimal percentage = "ANALITICO".equals(method) ? CENTO : OTTANTOTTO;
        if (!List.of("STORICO", "PREVISIONALE", "ANALITICO").contains(method))
            throw conflict("Metodo di calcolo 6035 non supportato.");
        BigDecimal amount = request.baseCalcolo().multiply(percentage)
            .divide(CENTO, 2, RoundingMode.HALF_UP);
        if (amount.signum() <= 0) throw conflict("Acconto 6035 nullo o a credito: nessuna proposta F24.");
        if (amount.compareTo(new BigDecimal("103.29")) < 0)
            throw conflict("Acconto 6035 inferiore alla soglia legale di €103,29: versamento non dovuto.");
        BigDecimal paid = sommaVersamenti("6035", request.annoRiferimento());
        verificaVersamentoNonNegativo(paid, "6035");
        if (paid.compareTo(amount) >= 0) throw conflict("Acconto 6035 già versato per importo pari o superiore alla proposta.");
        if (paid.signum() > 0)
            throw conflict("Acconto 6035 parzialmente versato: non è rateizzabile; riconciliazione manuale richiesta, nessuna seconda proposta.");
        BigDecimal remaining = amount;
        String key = "IVA-6035-" + request.annoRiferimento() + "-" + method + "-"
            + request.baseCalcolo().toPlainString() + "-" + request.hashProva().toLowerCase();
        var existing = proposte.findByChiaveIdempotenza(key);
        if (existing.isPresent()) return rispostaProposta(existing.get());
        String uniqueTaxKey = "6035-" + request.annoRiferimento();
        if (proposte.findByChiaveUnivocaTributo(uniqueTaxKey).isPresent())
            throw conflict("Esiste già una proposta 6035 per l'anno: non è possibile crearne una seconda con un metodo o una prova differente.");
        PropostaF24AnnualeIva value = new PropostaF24AnnualeIva();
        value.setChiaveUnivocaTributo(uniqueTaxKey);
        value.setAnnoRiferimento(request.annoRiferimento());
        value.setAnnoBaseCalcolo(baseYear);
        value.setCodiceTributo("6035");
        value.setMetodoCalcolo(method);
        value.setBaseCalcolo(request.baseCalcolo().setScale(2, RoundingMode.UNNECESSARY));
        value.setPercentualeCalcolo(percentage);
        value.setImportoProposto(remaining);
        value.setImportoGiaVersato(paid);
        value.setRiferimentoProva(request.riferimentoProva().trim());
        value.setHashProva(request.hashProva().toLowerCase());
        value.setChiaveIdempotenza(key);
        value.setScadenza(ScadenzeF24.prossimoGiornoLavorativo(LocalDate.of(request.annoRiferimento(), 12, 27)));
        try {
            return rispostaProposta(proposte.saveAndFlush(value));
        } catch (org.springframework.dao.DataIntegrityViolationException race) {
            throw conflict("Concorrenza creazione proposta 6035: esiste già una proposta per l'anno.");
        }
    }

    /**
     * Confirms that any 6035 payment used to reduce special-regime Q4 is the
     * single, complete payment of the one approved annual advance proposal.
     */
    public BigDecimal verificaAcconto6035Completo(Integer anno) {
        List<MovimentoF24> pagamenti = movimenti.findAllByCodiceTributoAndAnnoRiferimentoAndStato(
            "6035", anno, StatoMovimentoF24.VALIDATO);
        if (pagamenti.isEmpty()) return ZERO;
        if (pagamenti.size() != 1)
            throw conflict("Acconto 6035 presente in più movimenti: non è possibile verificare un pagamento unico e non rateizzato.");
        BigDecimal pagato = pagamenti.stream()
            .map(m -> nz(m.getImportoDebito()).subtract(nz(m.getImportoCredito())))
            .reduce(ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
        verificaVersamentoNonNegativo(pagato, "6035");
        if (pagato.signum() <= 0)
            throw conflict("Movimento 6035 senza pagamento netto positivo: riconciliazione manuale richiesta.");
        List<PropostaF24AnnualeIva> proposte6035 =
            proposte.findAllByAnnoRiferimentoAndCodiceTributoOrderByCreataIlDesc(anno, "6035");
        if (proposte6035.size() != 1)
            throw conflict("Pagamento 6035 senza una sola proposta annuale verificata: non può essere scomputato dal Q4.");
        if (!("6035-" + anno).equals(proposte6035.get(0).getChiaveUnivocaTributo()))
            throw conflict("Proposta 6035 senza chiave annuale univoca: scomputo Q4 bloccato.");
        BigDecimal atteso = nz(proposte6035.get(0).getImportoProposto());
        if (pagato.compareTo(atteso) != 0)
            throw conflict("Pagamento 6035 parziale o eccedente rispetto alla proposta: il Q4 non può scomputarlo automaticamente.");
        return pagato;
    }

    private void verificaLiquidazioniAnnualiComplete(Integer year, RegimeVersamentoTrimestrale regime) {
        int quarters = regime == RegimeVersamentoTrimestrale.SPECIALE_ART74_COMMA4 ? 4 : 3;
        List<LiquidazionePeriodicaIva> periods = liquidazioni.findAllByDalBetweenOrderByDalAsc(
            LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
        for (int q = 1; q <= quarters; q++) {
            LocalDate from = LocalDate.of(year, (q - 1) * 3 + 1, 1);
            LocalDate firstDay = LocalDate.of(year, q * 3, 1);
            LocalDate to = firstDay.withDayOfMonth(firstDay.lengthOfMonth());
            boolean confirmed = periods.stream().anyMatch(l -> l.getDal().equals(from)
                && l.getAl().equals(to) && l.getPeriodicita() == PeriodicitaIva.TRIMESTRALE
                && l.getStato() == StatoLiquidazionePeriodicaIva.CONFERMATA);
            if (!confirmed)
                throw conflict("Riconciliazione annuale bloccata: liquidazione Q" + q
                    + "/" + year + " mancante o non confermata.");
        }
    }

    private void verificaVersamentoNonNegativo(BigDecimal amount, String code) {
        if (amount.signum() < 0)
            throw conflict("Movimenti F24 a credito o compensazioni non separati per il codice "
                + code + ": riconciliazione manuale richiesta, proposta automatica bloccata.");
    }

    private BigDecimal sommaVersamenti(String code, Integer year) {
        if (!movimenti.findAllByCodiceTributoAndAnnoRiferimentoAndStato(
                code, year, StatoMovimentoF24.DA_VERIFICARE).isEmpty())
            throw conflict("Esistono movimenti F24 " + code + " non validati: riconciliazione/proposta bloccata.");
        return movimenti.findAllByCodiceTributoAndAnnoRiferimentoAndStato(code, year, StatoMovimentoF24.VALIDATO)
            .stream().map(m -> m.getImportoDebito().subtract(m.getImportoCredito()))
            .reduce(ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal sommaVersamentiPeriodici(Integer year) {
        RegimeVersamentoTrimestrale regime = configurazioni.findById(1L)
            .map(ConfigurazioneIva::getRegimeVersamentoTrimestrale)
            .orElse(null);
        List<String> codes = regime == RegimeVersamentoTrimestrale.SPECIALE_ART74_COMMA4
            ? List.of("6031", "6032", "6033", "6034")
            : List.of("6031", "6032", "6033");
        return codes.stream().map(code -> sommaVersamenti(code, year)).reduce(ZERO, BigDecimal::add);
    }

    private BigDecimal importoEffettivo(LiquidazionePeriodicaIva l) {
        if (rettifiche == null) return nz(l.getImportoDaVersare());
        return rettifiche.findTopByLiquidazioneIdOrderByVersioneDesc(l.getId())
            .map(LiquidazioneRettificaIva::getImportoDaVersare).map(this::nz).orElse(nz(l.getImportoDaVersare()));
    }

    private String snapshotEffettivo(LiquidazionePeriodicaIva l) {
        if (rettifiche == null) return l.getDatiSnapshot() == null ? "" : l.getDatiSnapshot();
        return rettifiche.findTopByLiquidazioneIdOrderByVersioneDesc(l.getId())
            .map(LiquidazioneRettificaIva::getHashSnapshot).orElse(hash(l.getDatiSnapshot()));
    }

    private boolean periodoTrimestraleEsatto(LiquidazionePeriodicaIva l, int q) {
        int year = l.getDal().getYear();
        return l.getDal().equals(LocalDate.of(year, (q - 1) * 3 + 1, 1))
            && l.getAl().equals(LocalDate.of(year, q * 3, 1).withDayOfMonth(LocalDate.of(year, q * 3, 1).lengthOfMonth()));
    }

    private int quarter(LocalDate date) { return (date.getMonthValue() - 1) / 3 + 1; }

    private String codiceTrimestre(int q) { return switch (q) {
        case 1 -> "6031"; case 2 -> "6032"; case 3 -> "6033";
        default -> throw conflict("Codice tributo trimestrale non previsto.");
    }; }

    private LocalDate scadenzaQuarter(int q, int year) {
        return ScadenzeF24.prossimoGiornoLavorativo(LocalDate.of(year, q * 3 + 2, 16));
    }

    private List<Long> origini(IvaDifferimentoTrimestrale value) {
        try {
            if (value.getLiquidazioniOrigineJson() == null) return new ArrayList<>(List.of(value.getLiquidazione().getId()));
            return mapper.readValue(value.getLiquidazioniOrigineJson(), new TypeReference<List<Long>>() {});
        } catch (Exception e) { throw conflict("Ledger differimento precedente illeggibile."); }
    }

    private DifferimentoIvaResponse rispostaDifferimento(IvaDifferimentoTrimestrale value) {
        return new DifferimentoIvaResponse(value.getId(), value.getLiquidazione().getId(),
            value.getLiquidazioneRiscossione() == null ? null : value.getLiquidazioneRiscossione().getId(),
            value.getAnno(), value.getTrimestre(), value.getImportoPeriodo(), value.getImportoRiportato(),
            value.getImportoAggregato(), value.getImportoDaVersare(), value.getStato(), value.getCodiceTributo(),
            value.getScadenza(), origini(value), value.getHashSnapshot(), value.getCreatoIl());
    }

    private RiconciliazioneAnnualeIvaResponse rispostaAnnuale(IvaRiconciliazioneAnnuale value) {
        return new RiconciliazioneAnnualeIvaResponse(value.getId(), value.getAnno(), value.getSaldoDichiarazione(),
            value.getInteressiDichiarazione(), value.getAccontoDichiarato(), value.getVersamentiPeriodiciDichiarati(),
            sommaVersamenti("6035", value.getAnno()), sommaVersamentiPeriodici(value.getAnno()),
            value.getRiferimentoDichiarazione(), value.getHashDichiarazione(), value.getStato(),
            value.getMotivoConferma(), value.getConfermataDa(), value.getConfermataIl());
    }

    private PropostaF24AnnualeIvaResponse rispostaProposta(PropostaF24AnnualeIva value) {
        return new PropostaF24AnnualeIvaResponse(value.getId(), value.getAnnoRiferimento(),
            value.getAnnoBaseCalcolo(), value.getCodiceTributo(), value.getMetodoCalcolo(),
            value.getBaseCalcolo(), value.getPercentualeCalcolo(), value.getImportoProposto(),
            value.getImportoGiaVersato(), value.getRiferimentoProva(), value.getHashProva(),
            value.getScadenza(), value.getCreataIl());
    }

    private BigDecimal nz(BigDecimal value) { return value == null ? ZERO : value; }

    private String write(List<Long> ids) {
        try { return mapper.writeValueAsString(ids); }
        catch (Exception e) { throw new IllegalStateException("Impossibile serializzare origini differimento.", e); }
    }

    private String hash(String value) {
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest((value == null ? "" : value).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) { throw new IllegalStateException("SHA-256 non disponibile.", e); }
    }

    private String utenteCorrente() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String name = authentication == null ? null : authentication.getName();
        return name == null || name.isBlank() ? "utente-non-identificato" : name.substring(0, Math.min(150, name.length()));
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
