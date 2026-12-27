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
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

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

}
