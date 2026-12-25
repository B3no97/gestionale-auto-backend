package com.example.gestionale_auto.contabilita.service;

import com.example.gestionale_auto.amministrazione.repository.AnagraficaAmministrativaRepository;
import com.example.gestionale_auto.contabilita.model.PrimaNota;
import com.example.gestionale_auto.contabilita.model.RigaPrimaNota;
import com.example.gestionale_auto.contabilita.repository.RigaPrimaNotaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PartitarioContabileServiceTest {
    private AnagraficaAmministrativaRepository anagrafiche;
    private RigaPrimaNotaRepository righe;
    private PartitarioContabileService service;

    @BeforeEach
    void setUp() {
        anagrafiche = mock(AnagraficaAmministrativaRepository.class);
        righe = mock(RigaPrimaNotaRepository.class);
        service = new PartitarioContabileService(anagrafiche, righe);
    }

    @Test
    void calcolaSaldoInizialeEMovimentiProgressiviDelPartitario() {
        Long anagraficaId = 55L;
        LocalDate dal = LocalDate.of(2026, 6, 1);
        LocalDate al = LocalDate.of(2026, 6, 30);
        when(anagrafiche.existsById(anagraficaId)).thenReturn(true);
        when(righe.saldoAperturaAnagrafica(anagraficaId, dal)).thenReturn(new BigDecimal("150.00"));
        when(righe.findMovimentiAnagrafica(anagraficaId, dal, al)).thenReturn(List.of(
            movimento(101L, LocalDate.of(2026, 6, 3), "Incasso parziale", "110", "Crediti clienti",
                1, new BigDecimal("50.00"), BigDecimal.ZERO),
            movimento(102L, LocalDate.of(2026, 6, 15), "Nota di credito", "110", "Crediti clienti",
                1, BigDecimal.ZERO, new BigDecimal("20.00"))
        ));

        var risultato = service.partitario(anagraficaId, dal, al);

        assertEquals(3, risultato.size());
        assertNull(risultato.get(0).primaNotaId());
        assertEquals(0, risultato.get(0).saldoProgressivo().compareTo(new BigDecimal("150.00")));
        assertEquals(0, risultato.get(1).saldoProgressivo().compareTo(new BigDecimal("200.00")));
        assertEquals(0, risultato.get(2).saldoProgressivo().compareTo(new BigDecimal("180.00")));
        assertEquals("110", risultato.get(1).contoCodice());
        assertEquals(101L, risultato.get(1).primaNotaId());
        assertEquals(0, risultato.get(1).dare().compareTo(new BigDecimal("50.00")));
        assertEquals(0, risultato.get(2).avere().compareTo(new BigDecimal("20.00")));
    }

    @Test
    void restituisceUnElencoVuotoSeNonCiSonoSaldoInizialeEMovimenti() {
        Long anagraficaId = 55L;
        LocalDate dal = LocalDate.of(2026, 6, 1);
        LocalDate al = LocalDate.of(2026, 6, 30);
        when(anagrafiche.existsById(anagraficaId)).thenReturn(true);
        when(righe.saldoAperturaAnagrafica(anagraficaId, dal)).thenReturn(BigDecimal.ZERO);
        when(righe.findMovimentiAnagrafica(anagraficaId, dal, al)).thenReturn(List.of());

        assertTrue(service.partitario(anagraficaId, dal, al).isEmpty());
    }

    @Test
    void nonCalcolaIlPartitarioPerUnIntervalloNonValido() {
        LocalDate dal = LocalDate.of(2026, 7, 1);
        LocalDate al = LocalDate.of(2026, 6, 30);

        assertThrows(org.springframework.web.server.ResponseStatusException.class,
            () -> service.partitario(55L, dal, al));
        verifyNoInteractions(anagrafiche, righe);
    }

    @Test
    void restituisceNotFoundPerUnaAnagraficaInesistente() {
        LocalDate dal = LocalDate.of(2026, 6, 1);
        LocalDate al = LocalDate.of(2026, 6, 30);
        when(anagrafiche.existsById(55L)).thenReturn(false);

        assertThrows(com.example.gestionale_auto.exception.NotFoundException.class,
            () -> service.partitario(55L, dal, al));
        verify(righe, never()).saldoAperturaAnagrafica(any(), any());
        verify(righe, never()).findMovimentiAnagrafica(any(), any(), any());
    }

    private RigaPrimaNota movimento(
            Long id, LocalDate data, String descrizione,
            String contoCodice, String contoDescrizione, Integer numeroRiga,
            BigDecimal dare, BigDecimal avere) {
        PrimaNota primaNota = new PrimaNota();
        primaNota.setId(id);
        primaNota.setDataRegistrazione(data);
        primaNota.setDescrizione(descrizione);

        RigaPrimaNota riga = new RigaPrimaNota();
        riga.setId(id);
        riga.setPrimaNota(primaNota);
        riga.setContoCodiceSnapshot(contoCodice);
        riga.setContoDescrizioneSnapshot(contoDescrizione);
        riga.setNumeroRiga(numeroRiga);
        riga.setDescrizione(descrizione);
        riga.setDare(dare);
        riga.setAvere(avere);
        return riga;
    }
}
