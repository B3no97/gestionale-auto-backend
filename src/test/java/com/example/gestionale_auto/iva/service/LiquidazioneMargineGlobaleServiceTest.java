package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.iva.dto.CreaLiquidazioneMargineGlobaleRequest;
import com.example.gestionale_auto.iva.dto.LiquidazioneMargineGlobaleResponse;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.LiquidazioneMargineGlobaleRepository;
import com.example.gestionale_auto.iva.repository.OperazioneMargineIvaRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LiquidazioneMargineGlobaleServiceTest {
    @Mock
    private LiquidazioneMargineGlobaleRepository liquidazioni;
    @Mock
    private OperazioneMargineIvaRepository operazioni;
    @Mock
    private MargineGlobaleService calcoli;

    private LiquidazioneMargineGlobaleService service;

    @BeforeEach
    void setUp() {
        service = new LiquidazioneMargineGlobaleService(liquidazioni, operazioni, calcoli, new ObjectMapper());
    }

    @Test
    void creaBozzaConSaldoInizialeEConservaLoSnapshot() {
        LocalDate dal = LocalDate.of(2026, 1, 1);
        LocalDate al = LocalDate.of(2026, 1, 31);
        BigDecimal apertura = new BigDecimal("125.50");
        when(liquidazioni.existsByStatoNotAndDalLessThanEqualAndAlGreaterThanEqual(
            StatoLiquidazioneMargineGlobale.ANNULLATA, al, dal)).thenReturn(false);
        when(liquidazioni.findTopByStatoNotAndAlBeforeOrderByAlDesc(
            StatoLiquidazioneMargineGlobale.ANNULLATA, dal)).thenReturn(Optional.empty());
        when(operazioni.findAllByDataOperazioneBetweenOrderByDataOperazioneAscIdAsc(dal, al)).thenReturn(List.of());
        when(calcoli.calcolaPeriodo(dal, al, apertura)).thenReturn(prospetto(dal, al, apertura));
        when(liquidazioni.save(any(LiquidazioneMargineGlobale.class))).thenAnswer(invocation -> {
            LiquidazioneMargineGlobale entity = invocation.getArgument(0);
            entity.setId(5L);
            return entity;
        });

        var response = service.creaBozza(new CreaLiquidazioneMargineGlobaleRequest(dal, al, apertura));

        assertEquals(5L, response.id());
        assertEquals(StatoLiquidazioneMargineGlobale.BOZZA, response.stato());
        assertEquals(apertura, response.prospetto().eccedenzaNegativaIniziale());
        verify(liquidazioni).save(any(LiquidazioneMargineGlobale.class));
    }

    @Test
    void confermaLaBozzaESalvaLaDataDiConferma() {
        LocalDate dal = LocalDate.of(2026, 1, 1);
        LocalDate al = LocalDate.of(2026, 1, 31);
        BigDecimal apertura = new BigDecimal("50.00");
        LiquidazioneMargineGlobale entity = new LiquidazioneMargineGlobale();
        entity.setId(8L);
        entity.setDal(dal);
        entity.setAl(al);
        entity.setPeriodicita(PeriodicitaIva.MENSILE);
        entity.setStato(StatoLiquidazioneMargineGlobale.BOZZA);
        entity.setRiportoNegativoIniziale(apertura);
        entity.setCreataDa("operatore");
        when(liquidazioni.findById(8L)).thenReturn(Optional.of(entity));
        when(liquidazioni.findTopByStatoNotAndAlBeforeOrderByAlDesc(
            StatoLiquidazioneMargineGlobale.ANNULLATA, dal)).thenReturn(Optional.empty());
        when(operazioni.findAllByDataOperazioneBetweenOrderByDataOperazioneAscIdAsc(dal, al)).thenReturn(List.of());
        when(calcoli.calcolaPeriodo(dal, al, apertura)).thenReturn(prospetto(dal, al, apertura));
        when(liquidazioni.save(any(LiquidazioneMargineGlobale.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.conferma(8L);

        assertEquals(StatoLiquidazioneMargineGlobale.CONFERMATA, response.stato());
        assertNotNull(response.confermataIl());
        assertNotNull(response.confermataDa());
    }


    @Test
    void annullaSoloBozzeConMotivoTracciato() {
        LocalDate dal = LocalDate.of(2026, 1, 1);
        LocalDate al = LocalDate.of(2026, 1, 31);
        LiquidazioneMargineGlobale entity = new LiquidazioneMargineGlobale();
        entity.setId(9L);
        entity.setDal(dal);
        entity.setAl(al);
        entity.setPeriodicita(PeriodicitaIva.MENSILE);
        entity.setStato(StatoLiquidazioneMargineGlobale.BOZZA);
        entity.setRiportoNegativoIniziale(BigDecimal.ZERO);
        entity.setDatiSnapshot("{\"dal\":\"2026-01-01\",\"al\":\"2026-01-31\",\"periodicita\":\"MENSILE\",\"corrispettiviVendita\":0.00,\"acquisti\":0.00,\"riparazioni\":0.00,\"speseAccessorie\":0.00,\"rettificheAcquisti\":0.00,\"rettificheVendite\":0.00,\"margineDelPeriodo\":0.00,\"eccedenzaNegativaIniziale\":0.00,\"margineDopoRiporto\":0.00,\"marginePositivoLordo\":0.00,\"eccedenzaNegativaDaRiportare\":0.00,\"operazioniConsiderate\":0,\"dettagli\":[],\"avvertenza\":\"test\"}");
        when(liquidazioni.findById(9L)).thenReturn(Optional.of(entity));
        when(liquidazioni.save(any(LiquidazioneMargineGlobale.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.annulla(9L, "Periodo inserito per errore");

        assertEquals(StatoLiquidazioneMargineGlobale.ANNULLATA, response.stato());
        assertEquals("Periodo inserito per errore", response.motivoAnnullamento());
        assertNotNull(response.annullataIl());
    }

    private LiquidazioneMargineGlobaleResponse prospetto(LocalDate dal, LocalDate al, BigDecimal apertura) {
        return new LiquidazioneMargineGlobaleResponse(dal, al, "MENSILE",
            new BigDecimal("500.00"), new BigDecimal("300.00"), BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("200.00"), apertura,
            new BigDecimal("150.00"), new BigDecimal("150.00"), BigDecimal.ZERO,
            new BigDecimal("150.00"), BigDecimal.ZERO, 0, List.of(), List.of(),
            "Simulazione test");
    }
}
