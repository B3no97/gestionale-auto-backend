package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.iva.dto.CreaLiquidazionePeriodicaIvaRequest;
import com.example.gestionale_auto.iva.dto.RegistroIvaRiepilogoResponse;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class LiquidazionePeriodicaIvaServiceTest {
    @Mock private DocumentoAmministrativoRepository documenti;
    @Mock private LiquidazionePeriodicaIvaRepository liquidazioni;
    @Mock private LiquidazioneMargineGlobaleRepository liquidazioniMargine;
    @Mock private RegistrazioneIvaRepository registrazioni;
    @Mock private OperazioneMargineIvaRepository operazioniMargine;
    @Mock private ConfigurazioneIvaRepository configurazioni;
    @Mock private RegistroIvaService registroIvaService;

    private LiquidazionePeriodicaIvaService service;
    private final LocalDate dal = LocalDate.of(2026, 1, 1);
    private final LocalDate al = LocalDate.of(2026, 1, 31);

    @BeforeEach
    void setUp() {
        service = new LiquidazionePeriodicaIvaService(documenti, liquidazioni, liquidazioniMargine,
            registrazioni, operazioniMargine, configurazioni, registroIvaService, new ObjectMapper());
        ConfigurazioneIva config = new ConfigurazioneIva();
        config.setId(1L);
        config.setRegimeFiscale(ConfigurazioneIva.RegimeFiscale.MARGINE);
        config.setMetodoMargine(MetodoMargine.GLOBALE);
        config.setPeriodicita(PeriodicitaIva.MENSILE);
        config.setStato(StatoConfigurazioneIva.CONFERMATA);
        lenient().when(configurazioni.findById(1L)).thenReturn(Optional.of(config));
    }

    @Test
    void bloccaBozzaSeEsisteDocumentoIvaDelPeriodoNonApprovatoNellAnteprimaAggregata() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(54L);
        documento.setDataDocumento(dal);
        documento.setDatiEstratti("""
            {"riepiloghiIva":[{"aliquotaIva":"22","imponibile":"100","imposta":"22"}]}
            """);
        when(documenti.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            any(LocalDate.class), any(LocalDate.class), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(documento), PageRequest.of(0, 5), 1));

        assertThrows(org.springframework.web.server.ResponseStatusException.class,
            () -> service.creaBozza(new CreaLiquidazionePeriodicaIvaRequest(dal, al, BigDecimal.ZERO)));
        org.mockito.Mockito.verify(liquidazioni, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void creaBozzaCalcolandoIvaOrdinariaECreditoDetraibile() {
        when(liquidazioni.existsByStatoNotAndDalLessThanEqualAndAlGreaterThanEqual(
            StatoLiquidazionePeriodicaIva.ANNULLATA, al, dal)).thenReturn(false);
        when(liquidazioni.findTopByStatoNotAndAlBeforeOrderByAlDesc(
            StatoLiquidazionePeriodicaIva.ANNULLATA, dal)).thenReturn(Optional.empty());
        when(registrazioni.findAllByDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(dal, al))
            .thenReturn(List.of());
        when(operazioniMargine.findAllByDataOperazioneBetweenOrderByDataOperazioneAscIdAsc(dal, al))
            .thenReturn(List.of());
        when(registroIvaService.registro(dal, al)).thenReturn(new RegistroIvaRiepilogoResponse(
            dal, al, new BigDecimal("500.00"), new BigDecimal("110.00"),
            new BigDecimal("100.00"), new BigDecimal("1000.00"),
            new BigDecimal("220.00"), BigDecimal.ZERO, List.of()));
        when(liquidazioni.save(org.mockito.ArgumentMatchers.any(LiquidazionePeriodicaIva.class)))
            .thenAnswer(invocation -> {
                LiquidazionePeriodicaIva entity = invocation.getArgument(0);
                entity.setId(12L);
                return entity;
            });

        var response = service.creaBozza(new CreaLiquidazionePeriodicaIvaRequest(dal, al, BigDecimal.ZERO));

        assertEquals(12L, response.id());
        assertEquals(StatoLiquidazionePeriodicaIva.BOZZA, response.stato());
        assertEquals(new BigDecimal("120.00"), response.prospetto().saldo());
        assertEquals(new BigDecimal("120.00"), response.prospetto().importoDaVersare());
        assertEquals(BigDecimal.ZERO.setScale(2), response.prospetto().creditoDaRiportare());
    }

    @Test
    void creaBozzaConCreditoQuandoIvaDetraibileSuperaIvaVendite() {
        when(liquidazioni.existsByStatoNotAndDalLessThanEqualAndAlGreaterThanEqual(
            StatoLiquidazionePeriodicaIva.ANNULLATA, al, dal)).thenReturn(false);
        when(liquidazioni.findTopByStatoNotAndAlBeforeOrderByAlDesc(
            StatoLiquidazionePeriodicaIva.ANNULLATA, dal)).thenReturn(Optional.empty());
        when(registrazioni.findAllByDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(dal, al))
            .thenReturn(List.of());
        when(operazioniMargine.findAllByDataOperazioneBetweenOrderByDataOperazioneAscIdAsc(dal, al))
            .thenReturn(List.of());
        when(registroIvaService.registro(dal, al)).thenReturn(new RegistroIvaRiepilogoResponse(
            dal, al, new BigDecimal("100.00"), new BigDecimal("22.00"),
            new BigDecimal("300.00"), new BigDecimal("1000.00"),
            new BigDecimal("220.00"), BigDecimal.ZERO, List.of()));
        when(liquidazioni.save(any(LiquidazionePeriodicaIva.class))).thenAnswer(invocation -> {
            LiquidazionePeriodicaIva entity = invocation.getArgument(0);
            entity.setId(13L);
            return entity;
        });

        var response = service.creaBozza(new CreaLiquidazionePeriodicaIvaRequest(dal, al, BigDecimal.ZERO));

        assertEquals(new BigDecimal("-200.00"), response.prospetto().saldo());
        assertEquals(new BigDecimal("0.00"), response.prospetto().importoDaVersare());
        assertEquals(new BigDecimal("200.00"), response.prospetto().creditoDaRiportare());
        assertEquals(StatoLiquidazionePeriodicaIva.BOZZA, response.stato());
    }

    @Test
    void bloccaLaLiquidazioneSeCiSonoRegistrazioniDaVerificare() {
        RegistrazioneIva registrazione = new RegistrazioneIva();
        registrazione.setStato(StatoRegistrazioneIva.DA_VERIFICARE);
        registrazione.setDirezione(RegistrazioneIva.Direzione.ACQUISTO);
        when(liquidazioni.existsByStatoNotAndDalLessThanEqualAndAlGreaterThanEqual(
            StatoLiquidazionePeriodicaIva.ANNULLATA, al, dal)).thenReturn(false);
        when(liquidazioni.findTopByStatoNotAndAlBeforeOrderByAlDesc(
            StatoLiquidazionePeriodicaIva.ANNULLATA, dal)).thenReturn(Optional.empty());
        when(registrazioni.findAllByDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(dal, al))
            .thenReturn(List.of(registrazione));

        assertThrows(org.springframework.web.server.ResponseStatusException.class,
            () -> service.creaBozza(new CreaLiquidazionePeriodicaIvaRequest(dal, al, BigDecimal.ZERO)));
    }

    @Test
    void richiedeChiusuraConfermataDelMargineQuandoCiSonoOperazioniMargine() {
        OperazioneMargineIva operazione = new OperazioneMargineIva();
        operazione.setStato(StatoOperazioneMargineIva.VALIDATA);
        when(liquidazioni.existsByStatoNotAndDalLessThanEqualAndAlGreaterThanEqual(
            StatoLiquidazionePeriodicaIva.ANNULLATA, al, dal)).thenReturn(false);
        when(liquidazioni.findTopByStatoNotAndAlBeforeOrderByAlDesc(
            StatoLiquidazionePeriodicaIva.ANNULLATA, dal)).thenReturn(Optional.empty());
        when(registrazioni.findAllByDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(dal, al))
            .thenReturn(List.of());
        when(operazioniMargine.findAllByDataOperazioneBetweenOrderByDataOperazioneAscIdAsc(dal, al))
            .thenReturn(List.of(operazione));
        when(liquidazioniMargine.findByDalAndAl(dal, al)).thenReturn(Optional.empty());

        assertThrows(org.springframework.web.server.ResponseStatusException.class,
            () -> service.creaBozza(new CreaLiquidazionePeriodicaIvaRequest(dal, al, BigDecimal.ZERO)));
    }

    @Test
    void annullaBozzaConservandoMotivoETracciaAudit() {
        LiquidazionePeriodicaIva bozza = new LiquidazionePeriodicaIva();
        bozza.setId(44L);
        bozza.setDal(dal);
        bozza.setAl(al);
        bozza.setPeriodicita(PeriodicitaIva.MENSILE);
        bozza.setStato(StatoLiquidazionePeriodicaIva.BOZZA);
        bozza.setDatiSnapshot("""
            {"dal":"2026-01-01","al":"2026-01-31","periodicita":"MENSILE",
             "ivaVenditeOrdinarie":0,"ivaMargine":0,"ivaVenditeTotali":0,
             "ivaDetraibile":0,"creditoPrecedente":0,"saldo":0,
             "importoDaVersare":0,"creditoDaRiportare":0,"righeRegistro":[],
             "avvertenza":"Prospetto gestionale non ufficiale"}
            """);
        when(liquidazioni.findById(44L)).thenReturn(Optional.of(bozza));
        when(liquidazioni.save(any(LiquidazionePeriodicaIva.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.annulla(44L, "Ricalcolo richiesto: bozza non ufficiale da sostituire.");

        assertEquals(StatoLiquidazionePeriodicaIva.ANNULLATA, response.stato());
        assertEquals(StatoLiquidazionePeriodicaIva.ANNULLATA, bozza.getStato());
        assertEquals("Ricalcolo richiesto: bozza non ufficiale da sostituire.", bozza.getMotivoAnnullamento());
        assertNotNull(bozza.getAnnullataIl());
        assertEquals("utente-non-identificato", bozza.getAnnullataDa());
    }

    @Test
    void rettificaConservaOriginaliEGeneraVersioniAppendOnlyConCascataCredito() {
        LiquidazionePeriodicaIva gennaio = liquidazioneConfermata(101L, dal, al, new BigDecimal("0.00"));
        LocalDate febbraioDal = LocalDate.of(2026, 2, 1);
        LocalDate febbraioAl = LocalDate.of(2026, 2, 28);
        LiquidazionePeriodicaIva febbraio = liquidazioneConfermata(102L, febbraioDal, febbraioAl, BigDecimal.ZERO);
        when(liquidazioni.findByIdForUpdate(101L)).thenReturn(Optional.of(gennaio));
        when(liquidazioni.findAllByDalGreaterThanEqualOrderByDalAsc(dal)).thenReturn(List.of(gennaio, febbraio));
        when(liquidazioni.findByIdForUpdate(102L)).thenReturn(Optional.of(febbraio));
        when(documenti.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            any(LocalDate.class), any(LocalDate.class), any(Pageable.class))).thenReturn(Page.empty());
        when(registrazioni.findAllByDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(
            any(LocalDate.class), any(LocalDate.class))).thenReturn(List.of());
        when(operazioniMargine.findAllByDataOperazioneBetweenOrderByDataOperazioneAscIdAsc(
            any(LocalDate.class), any(LocalDate.class))).thenReturn(List.of());
        when(liquidazioniMargine.findByDalAndAl(any(LocalDate.class), any(LocalDate.class))).thenReturn(Optional.empty());
        when(registroIvaService.registro(dal, al)).thenReturn(new RegistroIvaRiepilogoResponse(
            dal, al, BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("100.00"), BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, List.of()));
        when(registroIvaService.registro(febbraioDal, febbraioAl)).thenReturn(new RegistroIvaRiepilogoResponse(
            febbraioDal, febbraioAl, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            new BigDecimal("30.00"), BigDecimal.ZERO, List.of()));
        LiquidazioneRettificaIvaRepository versions = org.mockito.Mockito.mock(LiquidazioneRettificaIvaRepository.class);
        when(versions.countByLiquidazioneId(101L)).thenReturn(0L);
        when(versions.countByLiquidazioneId(102L)).thenReturn(0L);
        when(versions.save(any(LiquidazioneRettificaIva.class))).thenAnswer(invocation -> {
            LiquidazioneRettificaIva saved = invocation.getArgument(0);
            saved.setId(saved.getLiquidazione().getId() + 1000L);
            return saved;
        });
        ReflectionTestUtils.setField(service, "rettifiche", versions);

        var versionsCreated = service.rettifica(101L, "TEST rettifica base");

        assertEquals(2, versionsCreated.size());
        assertEquals(101L, versionsCreated.get(0).liquidazioneId());
        assertEquals(102L, versionsCreated.get(1).liquidazioneId());
        assertEquals(new BigDecimal("-100.00"), versionsCreated.get(0).saldo());
        assertEquals(new BigDecimal("30.00"), versionsCreated.get(1).creditoPrecedente().add(versionsCreated.get(1).saldo()));
        assertEquals("TEST rettifica base", versionsCreated.get(0).motivo());
        assertTrue(versionsCreated.get(1).motivo().contains("cascata"));
        assertEquals(64, versionsCreated.get(0).hashSnapshot().length());
        assertEquals(64, versionsCreated.get(1).hashSnapshot().length());
        assertEquals(StatoLiquidazionePeriodicaIva.CONFERMATA, gennaio.getStato());
        assertEquals(StatoLiquidazionePeriodicaIva.CONFERMATA, febbraio.getStato());
        verify(liquidazioni, org.mockito.Mockito.never()).save(any(LiquidazionePeriodicaIva.class));
        verify(versions, times(2)).save(any(LiquidazioneRettificaIva.class));
    }

    @Test
    void rettificaPeriodoSuccessivoUsaCreditoDellaVersionePrecedentePiuRecente() {
        LocalDate gennaioDal = LocalDate.of(2026, 1, 1);
        LocalDate gennaioAl = LocalDate.of(2026, 1, 31);
        LocalDate febbraioDal = LocalDate.of(2026, 2, 1);
        LocalDate febbraioAl = LocalDate.of(2026, 2, 28);
        LiquidazionePeriodicaIva gennaio = liquidazioneConfermata(101L, gennaioDal, gennaioAl, BigDecimal.ZERO);
        LiquidazionePeriodicaIva febbraio = liquidazioneConfermata(102L, febbraioDal, febbraioAl, BigDecimal.ZERO);
        when(liquidazioni.findByIdForUpdate(102L)).thenReturn(Optional.of(febbraio));
        when(liquidazioni.findAllByDalGreaterThanEqualOrderByDalAsc(febbraioDal)).thenReturn(List.of(febbraio));
        when(liquidazioni.findTopByStatoNotAndAlBeforeOrderByAlDesc(
            StatoLiquidazionePeriodicaIva.ANNULLATA, febbraioDal)).thenReturn(Optional.of(gennaio));
        when(documenti.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            any(LocalDate.class), any(LocalDate.class), any(Pageable.class))).thenReturn(Page.empty());
        when(registrazioni.findAllByDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(
            any(LocalDate.class), any(LocalDate.class))).thenReturn(List.of());
        when(operazioniMargine.findAllByDataOperazioneBetweenOrderByDataOperazioneAscIdAsc(
            any(LocalDate.class), any(LocalDate.class))).thenReturn(List.of());
        when(liquidazioniMargine.findByDalAndAl(any(LocalDate.class), any(LocalDate.class))).thenReturn(Optional.empty());
        when(registroIvaService.registro(febbraioDal, febbraioAl)).thenReturn(new RegistroIvaRiepilogoResponse(
            febbraioDal, febbraioAl, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            new BigDecimal("30.00"), BigDecimal.ZERO, List.of()));
        LiquidazioneRettificaIvaRepository versions = org.mockito.Mockito.mock(LiquidazioneRettificaIvaRepository.class);
        LiquidazioneRettificaIva previousVersion = new LiquidazioneRettificaIva();
        previousVersion.setLiquidazione(gennaio);
        previousVersion.setVersione(1);
        previousVersion.setCreditoDaRiportare(new BigDecimal("100.00"));
        when(versions.findTopByLiquidazioneIdOrderByVersioneDesc(101L)).thenReturn(Optional.of(previousVersion));
        when(versions.countByLiquidazioneId(102L)).thenReturn(0L);
        when(versions.save(any(LiquidazioneRettificaIva.class))).thenAnswer(invocation -> {
            LiquidazioneRettificaIva saved = invocation.getArgument(0);
            saved.setId(1102L);
            return saved;
        });
        ReflectionTestUtils.setField(service, "rettifiche", versions);

        var result = service.rettifica(102L, "TEST rettifica periodo successivo");

        assertEquals(1, result.size());
        assertEquals(new BigDecimal("100.00"), result.get(0).creditoPrecedente());
        assertEquals(new BigDecimal("-70.00"), result.get(0).saldo());
        assertEquals(new BigDecimal("70.00"), result.get(0).creditoDaRiportare());
    }


    @Test
    void nuovaBozzaRiportaCreditoDallaRettificaPiuRecenteDelPeriodoPrecedente() {
        LocalDate gennaioDal = LocalDate.of(2026, 1, 1);
        LocalDate gennaioAl = LocalDate.of(2026, 1, 31);
        LocalDate febbraioDal = LocalDate.of(2026, 2, 1);
        LocalDate febbraioAl = LocalDate.of(2026, 2, 28);
        LiquidazionePeriodicaIva gennaio = liquidazioneConfermata(201L, gennaioDal, gennaioAl, BigDecimal.ZERO);
        gennaio.setCreditoDaRiportare(new BigDecimal("25.00"));
        when(liquidazioni.existsByStatoNotAndDalLessThanEqualAndAlGreaterThanEqual(
            StatoLiquidazionePeriodicaIva.ANNULLATA, febbraioAl, febbraioDal)).thenReturn(false);
        when(liquidazioni.findTopByStatoNotAndAlBeforeOrderByAlDesc(
            StatoLiquidazionePeriodicaIva.ANNULLATA, febbraioDal)).thenReturn(Optional.of(gennaio));
        when(registrazioni.findAllByDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(febbraioDal, febbraioAl))
            .thenReturn(List.of());
        when(operazioniMargine.findAllByDataOperazioneBetweenOrderByDataOperazioneAscIdAsc(febbraioDal, febbraioAl))
            .thenReturn(List.of());
        when(documenti.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
            any(LocalDate.class), any(LocalDate.class), any(Pageable.class))).thenReturn(Page.empty());
        when(liquidazioniMargine.findByDalAndAl(febbraioDal, febbraioAl)).thenReturn(Optional.empty());
        when(registroIvaService.registro(febbraioDal, febbraioAl)).thenReturn(new RegistroIvaRiepilogoResponse(
            febbraioDal, febbraioAl, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, List.of()));
        LiquidazioneRettificaIvaRepository versions = mock(LiquidazioneRettificaIvaRepository.class);
        LiquidazioneRettificaIva latest = new LiquidazioneRettificaIva();
        latest.setLiquidazione(gennaio);
        latest.setVersione(2);
        latest.setCreditoDaRiportare(new BigDecimal("100.00"));
        when(versions.findTopByLiquidazioneIdOrderByVersioneDesc(201L)).thenReturn(Optional.of(latest));
        ReflectionTestUtils.setField(service, "rettifiche", versions);
        when(liquidazioni.save(any(LiquidazionePeriodicaIva.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.creaBozza(new CreaLiquidazionePeriodicaIvaRequest(
            febbraioDal, febbraioAl, new BigDecimal("25.00")));

        assertEquals(new BigDecimal("100.00"), response.prospetto().creditoPrecedente());
        assertEquals(new BigDecimal("-100.00"), response.prospetto().saldo());
        assertEquals(new BigDecimal("100.00"), response.prospetto().creditoDaRiportare());
    }


    private LiquidazionePeriodicaIva liquidazioneConfermata(Long id, LocalDate inizio, LocalDate fine, BigDecimal credito) {
        LiquidazionePeriodicaIva value = new LiquidazionePeriodicaIva();
        value.setId(id); value.setDal(inizio); value.setAl(fine);
        value.setPeriodicita(PeriodicitaIva.MENSILE);
        value.setStato(StatoLiquidazionePeriodicaIva.CONFERMATA);
        value.setCreditoPrecedente(credito); value.setSaldo(BigDecimal.ZERO);
        value.setImportoDaVersare(BigDecimal.ZERO); value.setCreditoDaRiportare(BigDecimal.ZERO);
        value.setDatiSnapshot("{}"); value.setCreataDa("test");
        return value;
    }

}