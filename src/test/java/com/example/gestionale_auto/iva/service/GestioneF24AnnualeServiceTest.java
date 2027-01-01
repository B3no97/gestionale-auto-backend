package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.iva.dto.*;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class GestioneF24AnnualeServiceTest {
    private IvaDifferimentoTrimestraleRepository differimenti;
    private IvaRiconciliazioneAnnualeRepository annuali;
    private PropostaF24AnnualeIvaRepository proposte;
    private MovimentoF24Repository movimenti;
    private LiquidazionePeriodicaIvaRepository liquidazioni;
    private ConfigurazioneIvaRepository configurazioni;
    private GestioneF24AnnualeService service;

    @BeforeEach
    void setUp() {
        differimenti = mock(IvaDifferimentoTrimestraleRepository.class);
        annuali = mock(IvaRiconciliazioneAnnualeRepository.class);
        proposte = mock(PropostaF24AnnualeIvaRepository.class);
        movimenti = mock(MovimentoF24Repository.class);
        liquidazioni = mock(LiquidazionePeriodicaIvaRepository.class);
        configurazioni = mock(ConfigurazioneIvaRepository.class);
        service = new GestioneF24AnnualeService(differimenti, annuali, proposte, movimenti,
            liquidazioni, configurazioni, new ObjectMapper());
        when(configurazioni.findById(1L)).thenReturn(Optional.of(configurazione(
            RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542)));
        when(movimenti.findAllByCodiceTributoAndAnnoRiferimentoAndStato(
            any(), any(), eq(StatoMovimentoF24.VALIDATO))).thenReturn(List.of());
        when(differimenti.save(any(IvaDifferimentoTrimestrale.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));
        when(annuali.saveAndFlush(any(IvaRiconciliazioneAnnuale.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));
        when(proposte.saveAndFlush(any(PropostaF24AnnualeIva.class)))
            .thenAnswer(invocation -> {
                PropostaF24AnnualeIva value = invocation.getArgument(0);
                value.setId(91L);
                return value;
            });
        when(proposte.saveAndFlush(any(PropostaF24AnnualeIva.class)))
            .thenAnswer(invocation -> {
                PropostaF24AnnualeIva value = invocation.getArgument(0);
                value.setId(92L);
                return value;
            });
    }

    @Test
    void differisceQ1SottoCentoERegistraLaFonte() {
        LiquidazionePeriodicaIva q1 = liquidazione(1L, 2026, 1, "80.00");
        when(liquidazioni.findByIdForUpdate(1L)).thenReturn(Optional.of(q1));
        when(differimenti.findByLiquidazioneId(1L)).thenReturn(Optional.empty());

        DifferimentoIvaResponse result = service.registraDifferimento(1L);

        assertEquals("DIFFERITO", result.stato());
        assertEquals(new BigDecimal("80.00"), result.importoAggregato());
        assertEquals(BigDecimal.ZERO.setScale(2), result.importoDaVersare());
        assertNull(result.scadenza());
        assertEquals(List.of(1L), result.liquidazioniOrigine());
        verify(differimenti).save(any(IvaDifferimentoTrimestrale.class));
    }

    @Test
    void aggregaQ1E_Q2EGeneraDebitoDaVersareAllaScadenzaQ2() {
        LiquidazionePeriodicaIva q1 = liquidazione(1L, 2026, 1, "80.00");
        IvaDifferimentoTrimestrale previous = new IvaDifferimentoTrimestrale();
        previous.setLiquidazione(q1);
        previous.setAnno(2026);
        previous.setTrimestre(1);
        previous.setImportoPeriodo(new BigDecimal("80.00"));
        previous.setImportoRiportato(new BigDecimal("0.00"));
        previous.setImportoAggregato(new BigDecimal("80.00"));
        previous.setImportoDaVersare(new BigDecimal("0.00"));
        previous.setStato("DIFFERITO");
        previous.setLiquidazioniOrigineJson("[1]");
        LiquidazionePeriodicaIva q2 = liquidazione(2L, 2026, 2, "60.00");
        when(liquidazioni.findByIdForUpdate(2L)).thenReturn(Optional.of(q2));
        when(liquidazioni.findByIdForUpdate(1L)).thenReturn(Optional.of(q1));
        when(liquidazioni.findAllByDalBetweenOrderByDalAsc(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 31)))
            .thenReturn(List.of(q1));
        when(differimenti.findByLiquidazioneId(1L)).thenReturn(Optional.of(previous));
        when(differimenti.findByLiquidazioneId(2L)).thenReturn(Optional.empty());
        when(differimenti.findTopByAnnoAndTrimestreLessThanAndStatoOrderByTrimestreDesc(2026, 2, "DIFFERITO"))
            .thenReturn(Optional.of(previous));

        DifferimentoIvaResponse result = service.registraDifferimento(2L);

        assertEquals("DA_VERSARE", result.stato());
        assertEquals("6032", result.codiceTributo());
        assertEquals(new BigDecimal("140.00"), result.importoDaVersare());
        assertEquals(LocalDate.of(2026, 8, 17), result.scadenza());
        assertEquals(List.of(1L, 2L), result.liquidazioniOrigine());
        assertEquals("ASSORBITO", previous.getStato());
        assertEquals(q2, previous.getLiquidazioneRiscossione());
    }

    @Test
    void q3SottoCentoRestaDovutoEntroIlSediciNovembre() {
        LiquidazionePeriodicaIva q2 = liquidazione(2L, 2026, 2, "0.00");
        LiquidazionePeriodicaIva q3 = liquidazione(3L, 2026, 3, "50.00");
        IvaDifferimentoTrimestrale prior = new IvaDifferimentoTrimestrale();
        prior.setLiquidazione(q2);
        prior.setAnno(2026);
        prior.setTrimestre(2);
        prior.setImportoPeriodo(new BigDecimal("0.00"));
        prior.setImportoRiportato(new BigDecimal("0.00"));
        prior.setImportoAggregato(new BigDecimal("0.00"));
        prior.setImportoDaVersare(new BigDecimal("0.00"));
        prior.setStato("DA_VERSARE");
        prior.setLiquidazioniOrigineJson("[2]");
        when(liquidazioni.findByIdForUpdate(3L)).thenReturn(Optional.of(q3));
        when(liquidazioni.findByIdForUpdate(2L)).thenReturn(Optional.of(q2));
        when(liquidazioni.findAllByDalBetweenOrderByDalAsc(LocalDate.of(2026, 4, 1), LocalDate.of(2026, 6, 30)))
            .thenReturn(List.of(q2));
        when(differimenti.findByLiquidazioneId(2L)).thenReturn(Optional.of(prior));
        when(differimenti.findByLiquidazioneId(3L)).thenReturn(Optional.empty());
        when(differimenti.findTopByAnnoAndTrimestreLessThanAndStatoOrderByTrimestreDesc(2026, 3, "DIFFERITO"))
            .thenReturn(Optional.empty());

        DifferimentoIvaResponse result = service.registraDifferimento(3L);

        assertEquals("DA_VERSARE", result.stato());
        assertEquals(new BigDecimal("50.00"), result.importoDaVersare());
        assertEquals(LocalDate.of(2026, 11, 16), result.scadenza());
    }

    @Test
    void aggregaDifferimentiFinoAlTerzoTrimestreConScadenza16Novembre() {
        LiquidazionePeriodicaIva q3 = liquidazione(3L, 2026, 3, "10.00");
        LiquidazionePeriodicaIva q2 = liquidazione(2L, 2026, 2, "10.00");
        when(liquidazioni.findByIdForUpdate(3L)).thenReturn(Optional.of(q3));
        when(liquidazioni.findByIdForUpdate(2L)).thenReturn(Optional.of(q2));
        when(liquidazioni.findAllByDalBetweenOrderByDalAsc(LocalDate.of(2026, 4, 1), LocalDate.of(2026, 6, 30)))
            .thenReturn(List.of(q2));
        IvaDifferimentoTrimestrale prior = new IvaDifferimentoTrimestrale();
        prior.setAnno(2026);
        prior.setTrimestre(2);
        prior.setImportoPeriodo(new BigDecimal("10.00"));
        prior.setImportoRiportato(new BigDecimal("80.00"));
        prior.setImportoAggregato(new BigDecimal("90.00"));
        prior.setImportoDaVersare(BigDecimal.ZERO);
        prior.setStato("DIFFERITO");
        prior.setLiquidazioniOrigineJson("[1,2]");
        when(differimenti.findByLiquidazioneId(2L)).thenReturn(Optional.of(prior));
        when(differimenti.findByLiquidazioneId(3L)).thenReturn(Optional.empty());
        when(differimenti.findTopByAnnoAndTrimestreLessThanAndStatoOrderByTrimestreDesc(2026, 3, "DIFFERITO"))
            .thenReturn(Optional.of(prior));

        DifferimentoIvaResponse result = service.registraDifferimento(3L);

        assertEquals("DA_VERSARE", result.stato());
        assertEquals(new BigDecimal("100.00"), result.importoAggregato());
        assertEquals(new BigDecimal("100.00"), result.importoDaVersare());
        assertEquals(LocalDate.of(2026, 11, 16), result.scadenza());
        assertEquals("ASSORBITO", prior.getStato());
    }

    @Test
    void bloccaDifferimentoSeLiquidazioneTrimestrePrecedenteManca() {
        LiquidazionePeriodicaIva q2 = liquidazione(2L, 2026, 2, "50.00");
        when(liquidazioni.findByIdForUpdate(2L)).thenReturn(Optional.of(q2));
        when(liquidazioni.findAllByDalBetweenOrderByDalAsc(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 31)))
            .thenReturn(List.of());

        assertThrows(ResponseStatusException.class, () -> service.registraDifferimento(2L));
        verify(differimenti, never()).save(any(IvaDifferimentoTrimestrale.class));
    }

    @Test
    void bloccaPropostaAutomaticaSeF24PrecedenteRisultaParziale() {
        LiquidazionePeriodicaIva q1 = liquidazione(1L, 2026, 1, "150.00");
        when(liquidazioni.findByIdForUpdate(1L)).thenReturn(Optional.of(q1));
        when(differimenti.findByLiquidazioneId(1L)).thenReturn(Optional.empty());
        MovimentoF24 partial = new MovimentoF24();
        partial.setImportoDebito(new BigDecimal("100.00"));
        partial.setImportoCredito(new BigDecimal("0.00"));
        when(movimenti.findAllByCodiceTributoAndAnnoRiferimentoAndStato(
            "6031", 2026, StatoMovimentoF24.VALIDATO)).thenReturn(List.of(partial));

        DifferimentoIvaResponse result = service.registraDifferimento(1L);

        assertEquals("PAGAMENTO_PARZIALE_DA_RICONCILIARE", result.stato());
        assertEquals(BigDecimal.ZERO.setScale(2), result.importoDaVersare());
        assertNull(result.scadenza());
    }

    @Test
    void nonApplicaDifferimentoAlTrimestraleSpecialeArt74() {
        when(configurazioni.findById(1L)).thenReturn(Optional.of(configurazione(
            RegimeVersamentoTrimestrale.SPECIALE_ART74_COMMA4)));
        LiquidazionePeriodicaIva q1 = liquidazione(1L, 2026, 1, "50.00");
        when(liquidazioni.findByIdForUpdate(1L)).thenReturn(Optional.of(q1));

        assertThrows(ResponseStatusException.class, () -> service.registraDifferimento(1L));
        verify(differimenti, never()).save(any());
    }

    @Test
    void confermaRiconciliazioneAnnualeSoloSeVersamentiF24Coincidono() {
        String hash = "a".repeat(64);
        when(annuali.findByAnno(2026)).thenReturn(Optional.empty());
        var request = new ConfermaRiconciliazioneAnnualeIvaRequest(2026,
            new BigDecimal("250.00"), BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("300.00"),
            "Dichiarazione IVA 2026", hash, "Riconciliazione sintetica di test");
        assertThrows(ResponseStatusException.class, () -> service.confermaRiconciliazioneAnnuale(request));
        verify(annuali, never()).save(any());
    }

    @Test
    void confermaRiconciliazioneSoloConTreLiquidazioniQ1Q2Q3Confermate() {
        when(annuali.findByAnno(2026)).thenReturn(Optional.empty());
        when(liquidazioni.findAllByDalBetweenOrderByDalAsc(
            LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)))
            .thenReturn(List.of(liquidazione(1L, 2026, 1, "0.00"),
                liquidazione(2L, 2026, 2, "0.00"), liquidazione(3L, 2026, 3, "0.00")));
        var request = new ConfermaRiconciliazioneAnnualeIvaRequest(2026,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            "Dichiarazione IVA 2026", "d".repeat(64), "Conferma test H2");

        RiconciliazioneAnnualeIvaResponse response = service.confermaRiconciliazioneAnnuale(request);

        assertEquals("CONFERMATA", response.stato());
        assertEquals(2026, response.anno());
        assertEquals(BigDecimal.ZERO.setScale(2), response.accontoF24Riconciliato());
        verify(annuali).saveAndFlush(any(IvaRiconciliazioneAnnuale.class));
    }

    @Test
    void generaPropostaSaldo6099SoloDaDichiarazioneAnnualeConfermata() {
        IvaRiconciliazioneAnnuale annual = new IvaRiconciliazioneAnnuale();
        annual.setId(5L);
        annual.setAnno(2025);
        annual.setSaldoDichiarazione(new BigDecimal("250.00"));
        annual.setAccontoDichiarato(new BigDecimal("100.00"));
        annual.setVersamentiPeriodiciDichiarati(new BigDecimal("300.00"));
        annual.setRiferimentoDichiarazione("Dichiarazione IVA 2025");
        annual.setHashDichiarazione("b".repeat(64));
        annual.setStato("CONFERMATA");
        when(annuali.findByAnno(2025)).thenReturn(Optional.of(annual));
        when(proposte.findByChiaveIdempotenza(any())).thenReturn(Optional.empty());

        PropostaF24AnnualeIvaResponse result = service.generaPropostaSaldoAnnuale(2025);

        assertEquals("6099", result.codiceTributo());
        assertEquals(new BigDecimal("250.00"), result.importoProposto());
        assertEquals(LocalDate.of(2026, 3, 16), result.scadenza());
        verify(proposte).saveAndFlush(any(PropostaF24AnnualeIva.class));
    }

    @Test
    void bloccaSecondaProposta6035ConMetodoDiversoNelloStessoAnno() {
        PropostaF24AnnualeIva existing = new PropostaF24AnnualeIva();
        existing.setImportoProposto(new BigDecimal("180.00"));
        existing.setChiaveUnivocaTributo("6035-2026");
        when(proposte.findByChiaveUnivocaTributo("6035-2026")).thenReturn(Optional.of(existing));

        assertThrows(ResponseStatusException.class, () -> service.generaPropostaAcconto(
            new PropostaAccontoIvaRequest(2026, "PREVISIONALE", new BigDecimal("250.00"),
                "Previsione dicembre 2026", "9".repeat(64))));
        verify(proposte, never()).saveAndFlush(any(PropostaF24AnnualeIva.class));
    }

    @Test
    void bloccaNuovaProposta6035SeEsistePagamentoParzialeNonRateizzabile() {
        IvaRiconciliazioneAnnuale prior = new IvaRiconciliazioneAnnuale();
        prior.setAnno(2025);
        prior.setSaldoDichiarazione(new BigDecimal("200.00"));
        prior.setInteressiDichiarazione(new BigDecimal("20.00"));
        prior.setAccontoDichiarato(new BigDecimal("100.00"));
        prior.setHashDichiarazione("a".repeat(64));
        prior.setStato("CONFERMATA");
        when(annuali.findByAnno(2025)).thenReturn(Optional.of(prior));
        MovimentoF24 partial = new MovimentoF24();
        partial.setImportoDebito(new BigDecimal("50.00"));
        partial.setImportoCredito(BigDecimal.ZERO);
        partial.setStato(StatoMovimentoF24.VALIDATO);
        when(movimenti.findAllByCodiceTributoAndAnnoRiferimentoAndStato(
            "6035", 2026, StatoMovimentoF24.VALIDATO)).thenReturn(List.of(partial));

        assertThrows(ResponseStatusException.class, () -> service.generaPropostaAcconto(
            new PropostaAccontoIvaRequest(2026, "STORICO", new BigDecimal("280.00"),
                "Dichiarazione annuale 2025", "a".repeat(64))));
        verify(proposte, never()).save(any(PropostaF24AnnualeIva.class));
    }

    @Test
    void generaAccontoStorico6035AllOttantottoPercentoDellaBaseAnnualeVerificata() {
        IvaRiconciliazioneAnnuale prior = new IvaRiconciliazioneAnnuale();
        prior.setAnno(2025);
        prior.setSaldoDichiarazione(new BigDecimal("200.00"));
        prior.setInteressiDichiarazione(new BigDecimal("20.00"));
        prior.setAccontoDichiarato(new BigDecimal("100.00"));
        prior.setHashDichiarazione("c".repeat(64));
        prior.setStato("CONFERMATA");
        when(annuali.findByAnno(2025)).thenReturn(Optional.of(prior));
        when(proposte.findByChiaveIdempotenza(any())).thenReturn(Optional.empty());

        PropostaF24AnnualeIvaResponse result = service.generaPropostaAcconto(
            new PropostaAccontoIvaRequest(2026, "STORICO", new BigDecimal("280.00"),
                "Dichiarazione annuale 2025", "c".repeat(64)));

        assertEquals("6035", result.codiceTributo());
        assertEquals(new BigDecimal("88.00"), result.percentualeCalcolo());
        assertEquals(new BigDecimal("246.40"), result.importoProposto());
        assertEquals(LocalDate.of(2026, 12, 28), result.scadenza());
    }

    @Test
    void nonPropone6035SeInferioreAllaSogliaLegale103Euro29() {
        IvaRiconciliazioneAnnuale prior = new IvaRiconciliazioneAnnuale();
        prior.setAnno(2025);
        prior.setSaldoDichiarazione(new BigDecimal("100.00"));
        prior.setInteressiDichiarazione(BigDecimal.ZERO);
        prior.setAccontoDichiarato(BigDecimal.ZERO);
        prior.setHashDichiarazione("e".repeat(64));
        prior.setStato("CONFERMATA");
        when(annuali.findByAnno(2025)).thenReturn(Optional.of(prior));
        when(proposte.findByChiaveIdempotenza(any())).thenReturn(Optional.empty());

        assertThrows(ResponseStatusException.class, () -> service.generaPropostaAcconto(
            new PropostaAccontoIvaRequest(2026, "STORICO", new BigDecimal("100.00"),
                "Dichiarazione annuale 2025", "e".repeat(64))));
    }

    @Test
    void consente6035EsattamenteAllaSogliaLegale103Euro29() {
        IvaRiconciliazioneAnnuale prior = new IvaRiconciliazioneAnnuale();
        prior.setAnno(2025);
        prior.setSaldoDichiarazione(new BigDecimal("117.38"));
        prior.setInteressiDichiarazione(BigDecimal.ZERO);
        prior.setAccontoDichiarato(BigDecimal.ZERO);
        prior.setHashDichiarazione("f".repeat(64));
        prior.setStato("CONFERMATA");
        when(annuali.findByAnno(2025)).thenReturn(Optional.of(prior));
        when(proposte.findByChiaveIdempotenza(any())).thenReturn(Optional.empty());
        when(proposte.saveAndFlush(any(PropostaF24AnnualeIva.class))).thenAnswer(invocation -> {
            PropostaF24AnnualeIva value = invocation.getArgument(0);
            value.setId(100L);
            return value;
        });

        PropostaF24AnnualeIvaResponse result = service.generaPropostaAcconto(
            new PropostaAccontoIvaRequest(2026, "STORICO", new BigDecimal("117.38"),
                "Dichiarazione annuale 2025", "f".repeat(64)));

        assertEquals(new BigDecimal("103.29"), result.importoProposto());
    }

    @Test
    void riconosce6035SoloSeUnicoMovimentoEPropostaSonoPagatiPerIntero() {
        PropostaF24AnnualeIva proposal = new PropostaF24AnnualeIva();
        proposal.setImportoProposto(new BigDecimal("103.29"));
        proposal.setChiaveUnivocaTributo("6035-2026");
        when(proposte.findAllByAnnoRiferimentoAndCodiceTributoOrderByCreataIlDesc(2026, "6035"))
            .thenReturn(List.of(proposal));
        MovimentoF24 payment = new MovimentoF24();
        payment.setImportoDebito(new BigDecimal("103.29"));
        payment.setImportoCredito(BigDecimal.ZERO);
        when(movimenti.findAllByCodiceTributoAndAnnoRiferimentoAndStato(
            "6035", 2026, StatoMovimentoF24.VALIDATO)).thenReturn(List.of(payment));

        assertEquals(new BigDecimal("103.29"), service.verificaAcconto6035Completo(2026));
    }

    @Test
    void bloccaScomputo6035SePagamentoParziale() {
        PropostaF24AnnualeIva proposal = new PropostaF24AnnualeIva();
        proposal.setImportoProposto(new BigDecimal("103.29"));
        proposal.setChiaveUnivocaTributo("6035-2026");
        when(proposte.findAllByAnnoRiferimentoAndCodiceTributoOrderByCreataIlDesc(2026, "6035"))
            .thenReturn(List.of(proposal));
        MovimentoF24 payment = new MovimentoF24();
        payment.setImportoDebito(new BigDecimal("50.00"));
        payment.setImportoCredito(BigDecimal.ZERO);
        when(movimenti.findAllByCodiceTributoAndAnnoRiferimentoAndStato(
            "6035", 2026, StatoMovimentoF24.VALIDATO)).thenReturn(List.of(payment));

        assertThrows(ResponseStatusException.class, () -> service.verificaAcconto6035Completo(2026));
    }

    @Test
    void bloccaScomputo6035SeMancaPropostaAnnuale() {
        MovimentoF24 payment = new MovimentoF24();
        payment.setImportoDebito(new BigDecimal("103.29"));
        payment.setImportoCredito(BigDecimal.ZERO);
        when(movimenti.findAllByCodiceTributoAndAnnoRiferimentoAndStato(
            "6035", 2026, StatoMovimentoF24.VALIDATO)).thenReturn(List.of(payment));
        when(proposte.findAllByAnnoRiferimentoAndCodiceTributoOrderByCreataIlDesc(2026, "6035"))
            .thenReturn(List.of());

        assertThrows(ResponseStatusException.class, () -> service.verificaAcconto6035Completo(2026));
    }

    private ConfigurazioneIva configurazione(RegimeVersamentoTrimestrale regime) {
        ConfigurazioneIva value = new ConfigurazioneIva();
        value.setStato(StatoConfigurazioneIva.CONFERMATA);
        value.setPeriodicita(PeriodicitaIva.TRIMESTRALE);
        value.setRegimeVersamentoTrimestrale(regime);
        return value;
    }

    private LiquidazionePeriodicaIva liquidazione(Long id, int year, int quarter, String amount) {
        LiquidazionePeriodicaIva value = new LiquidazionePeriodicaIva();
        value.setId(id);
        value.setDal(LocalDate.of(year, (quarter - 1) * 3 + 1, 1));
        value.setAl(LocalDate.of(year, quarter * 3, 1)
            .withDayOfMonth(LocalDate.of(year, quarter * 3, 1).lengthOfMonth()));
        value.setPeriodicita(PeriodicitaIva.TRIMESTRALE);
        value.setStato(StatoLiquidazionePeriodicaIva.CONFERMATA);
        value.setImportoDaVersare(new BigDecimal(amount));
        value.setDatiSnapshot("{\"saldo\":" + amount + "}");
        return value;
    }
}
