package com.example.gestionale_auto.contabilita.service;

import com.example.gestionale_auto.contabilita.model.*;
import com.example.gestionale_auto.contabilita.dto.MastroContabileRigaResponse;
import com.example.gestionale_auto.contabilita.repository.*;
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

class PeriodiContabiliServiceTest {
    private PeriodoContabileRepository periodi;
    private EventoPeriodoContabileRepository eventi;
    private PrimaNotaRepository primaNota;
    private RigaPrimaNotaRepository righe;
    private ContoContabileRepository conti;
    private PeriodiContabiliService service;

    @BeforeEach
    void setUp() {
        periodi = mock(PeriodoContabileRepository.class);
        eventi = mock(EventoPeriodoContabileRepository.class);
        primaNota = mock(PrimaNotaRepository.class);
        righe = mock(RigaPrimaNotaRepository.class);
        conti = mock(ContoContabileRepository.class);
        service = new PeriodiContabiliService(periodi, eventi, primaNota, righe, conti);
    }

    @Test
    void nonCreaPeriodiSovrapposti() {
        when(periodi.existsByDataInizioLessThanEqualAndDataFineGreaterThanEqual(
            LocalDate.of(2026, 12, 31), LocalDate.of(2026, 1, 1))).thenReturn(true);

        assertThrows(ResponseStatusException.class, () -> service.crea(
            new com.example.gestionale_auto.contabilita.dto.PeriodoContabileRequest(
                2026, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))));
        verify(periodi, never()).save(any());
    }

    @Test
    void nonChiudeUnPeriodoConBozzeDaCompletare() {
        PeriodoContabile periodo = periodoAperto();
        when(periodi.findById(2026L)).thenReturn(Optional.of(periodo));
        when(primaNota.countByDataRegistrazioneBetweenAndStato(
            periodo.getDataInizio(), periodo.getDataFine(), StatoPrimaNota.BOZZA)).thenReturn(2L);

        assertThrows(ResponseStatusException.class, () -> service.chiudi(2026L, "Chiusura esercizio"));
        assertEquals(StatoPeriodoContabile.APERTO, periodo.getStato());
        verify(periodi, never()).save(any());
    }

    @Test
    void chiudeIlPeriodoSoloDopoLaRevisioneDelleBozze() {
        PeriodoContabile periodo = periodoAperto();
        when(periodi.findById(2026L)).thenReturn(Optional.of(periodo));
        when(primaNota.countByDataRegistrazioneBetweenAndStato(
            periodo.getDataInizio(), periodo.getDataFine(), StatoPrimaNota.BOZZA)).thenReturn(0L);
        when(periodi.save(any(PeriodoContabile.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.chiudi(2026L, "Chiusura verificata");

        assertEquals(StatoPeriodoContabile.CHIUSO, response.stato());
        assertNotNull(response.chiusoIl());
        verify(eventi).save(any(EventoPeriodoContabile.class));
    }

    @Test
    void mastroIncludeSaldoAperturaCalcolatoSulleRegistrazioniPrecedenti() {
        Long contoId = 7L;
        LocalDate dal = LocalDate.of(2026, 6, 1);
        when(conti.existsById(contoId)).thenReturn(true);
        when(righe.saldoAperturaConto(contoId, dal)).thenReturn(new BigDecimal("150.00"));

        ContoContabile conto = new ContoContabile();
        conto.setId(contoId);
        conto.setCodice("100");
        conto.setDescrizione("Banca");
        PrimaNota entry = new PrimaNota();
        entry.setId(50L);
        entry.setDataRegistrazione(dal);
        entry.setDescrizione("Incasso cliente");
        RigaPrimaNota movimento = new RigaPrimaNota();
        movimento.setPrimaNota(entry);
        movimento.setConto(conto);
        movimento.setNumeroRiga(1);
        movimento.setDare(new BigDecimal("20.00"));
        movimento.setAvere(BigDecimal.ZERO);
        when(righe.findMovimentiConto(contoId, dal, LocalDate.of(2026, 6, 30)))
            .thenReturn(List.of(movimento));

        List<MastroContabileRigaResponse> risultato =
            service.mastro(contoId, dal, LocalDate.of(2026, 6, 30));

        assertEquals(2, risultato.size());
        assertNull(risultato.get(0).primaNotaId());
        assertEquals("Saldo iniziale al " + dal, risultato.get(0).descrizione());
        assertEquals(0, risultato.get(0).dare().compareTo(new BigDecimal("150.00")));
        assertEquals(0, risultato.get(0).saldoProgressivo().compareTo(new BigDecimal("150.00")));
        assertEquals(0, risultato.get(1).saldoProgressivo().compareTo(new BigDecimal("170.00")));
    }

    private PeriodoContabile periodoAperto() {
        PeriodoContabile periodo = new PeriodoContabile();
        periodo.setId(2026L);
        periodo.setAnno(2026);
        periodo.setDataInizio(LocalDate.of(2026, 1, 1));
        periodo.setDataFine(LocalDate.of(2026, 12, 31));
        periodo.setStato(StatoPeriodoContabile.APERTO);
        return periodo;
    }
}
