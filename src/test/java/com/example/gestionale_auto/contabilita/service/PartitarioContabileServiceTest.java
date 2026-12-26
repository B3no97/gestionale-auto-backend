package com.example.gestionale_auto.contabilita.service;

import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.repository.AnagraficaAmministrativaRepository;
import com.example.gestionale_auto.contabilita.model.PrimaNota;
import com.example.gestionale_auto.contabilita.model.RigaPrimaNota;
import com.example.gestionale_auto.contabilita.model.TipoPartitarioConto;
import com.example.gestionale_auto.contabilita.repository.RigaPrimaNotaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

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
        when(anagrafiche.findById(anagraficaId)).thenReturn(Optional.of(anagrafica(AnagraficaAmministrativa.Ruolo.CLIENTE)));
        when(righe.saldoAperturaAnagrafica(anagraficaId, TipoPartitarioConto.CLIENTE, dal)).thenReturn(new BigDecimal("150.00"));
        when(righe.findMovimentiAnagrafica(anagraficaId, TipoPartitarioConto.CLIENTE, dal, al)).thenReturn(List.of(
            movimento(101L, LocalDate.of(2026, 6, 3), "Incasso parziale", "110", "Crediti clienti",
                1, new BigDecimal("50.00"), BigDecimal.ZERO),
            movimento(102L, LocalDate.of(2026, 6, 15), "Nota di credito", "110", "Crediti clienti",
                1, BigDecimal.ZERO, new BigDecimal("20.00"))
        ));

        var risultato = service.partitario(TipoPartitarioConto.CLIENTE, anagraficaId, dal, al);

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
    void riconciliaSaldoFinalePartitarioConContoControlloSuMovimentiSintetici() {
        Long anagraficaId = 55L;
        LocalDate dal = LocalDate.of(2026, 6, 1);
        LocalDate al = LocalDate.of(2026, 6, 30);
        BigDecimal aperturaControllo = new BigDecimal("150.00");
        List<RigaPrimaNota> movimenti = List.of(
            movimento(201L, LocalDate.of(2026, 6, 3), "Fattura cliente", "110", "Crediti clienti",
                1, new BigDecimal("50.00"), BigDecimal.ZERO),
            movimento(202L, LocalDate.of(2026, 6, 15), "Nota di credito", "110", "Crediti clienti",
                1, BigDecimal.ZERO, new BigDecimal("20.00"))
        );
        when(anagrafiche.findById(anagraficaId))
            .thenReturn(Optional.of(anagrafica(AnagraficaAmministrativa.Ruolo.CLIENTE)));
        when(righe.saldoAperturaAnagrafica(anagraficaId, TipoPartitarioConto.CLIENTE, dal))
            .thenReturn(aperturaControllo);
        when(righe.findMovimentiAnagrafica(anagraficaId, TipoPartitarioConto.CLIENTE, dal, al))
            .thenReturn(movimenti);

        var partitario = service.partitario(TipoPartitarioConto.CLIENTE, anagraficaId, dal, al);
        BigDecimal dareControllo = movimenti.stream().map(RigaPrimaNota::getDare)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal avereControllo = movimenti.stream().map(RigaPrimaNota::getAvere)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal saldoContoControllo = aperturaControllo.add(dareControllo).subtract(avereControllo);
        BigDecimal saldoFinalePartitario = partitario.get(partitario.size() - 1).saldoProgressivo();

        assertEquals(0, saldoFinalePartitario.compareTo(new BigDecimal("180.00")));
        assertEquals(0, saldoFinalePartitario.compareTo(saldoContoControllo));
    }

    @Test
    void restituisceUnElencoVuotoSeNonCiSonoSaldoInizialeEMovimenti() {
        Long anagraficaId = 55L;
        LocalDate dal = LocalDate.of(2026, 6, 1);
        LocalDate al = LocalDate.of(2026, 6, 30);
        when(anagrafiche.findById(anagraficaId))
            .thenReturn(Optional.of(anagrafica(AnagraficaAmministrativa.Ruolo.CLIENTE)));
        when(righe.saldoAperturaAnagrafica(anagraficaId, TipoPartitarioConto.CLIENTE, dal))
            .thenReturn(BigDecimal.ZERO);
        when(righe.findMovimentiAnagrafica(anagraficaId, TipoPartitarioConto.CLIENTE, dal, al))
            .thenReturn(List.of());

        assertTrue(service.partitario(TipoPartitarioConto.CLIENTE, anagraficaId, dal, al).isEmpty());
    }

    @Test
    void nonCalcolaIlPartitarioPerUnIntervalloNonValido() {
        LocalDate dal = LocalDate.of(2026, 7, 1);
        LocalDate al = LocalDate.of(2026, 6, 30);

        assertThrows(org.springframework.web.server.ResponseStatusException.class,
            () -> service.partitario(TipoPartitarioConto.CLIENTE, 55L, dal, al));
        verifyNoInteractions(anagrafiche, righe);
    }

    @Test
    void restituisceNotFoundPerUnaAnagraficaInesistente() {
        LocalDate dal = LocalDate.of(2026, 6, 1);
        LocalDate al = LocalDate.of(2026, 6, 30);
        when(anagrafiche.findById(55L)).thenReturn(Optional.empty());

        assertThrows(com.example.gestionale_auto.exception.NotFoundException.class,
            () -> service.partitario(TipoPartitarioConto.CLIENTE, 55L, dal, al));
        verify(righe, never()).saldoAperturaAnagrafica(any(), any(), any());
        verify(righe, never()).findMovimentiAnagrafica(any(), any(), any(), any());
    }

    @Test
    void nonCompensaIlPartitarioClienteConQuelloFornitoreDellaStessaAnagrafica() {
        Long anagraficaId = 55L;
        LocalDate dal = LocalDate.of(2026, 6, 1);
        LocalDate al = LocalDate.of(2026, 6, 30);
        when(anagrafiche.findById(anagraficaId))
            .thenReturn(Optional.of(anagrafica(AnagraficaAmministrativa.Ruolo.ENTRAMBI)));
        when(righe.saldoAperturaAnagrafica(anagraficaId, TipoPartitarioConto.CLIENTE, dal))
            .thenReturn(new BigDecimal("100.00"));
        when(righe.findMovimentiAnagrafica(anagraficaId, TipoPartitarioConto.CLIENTE, dal, al))
            .thenReturn(List.of());

        var saldoCliente = service.partitario(TipoPartitarioConto.CLIENTE, anagraficaId, dal, al);

        when(righe.saldoAperturaAnagrafica(anagraficaId, TipoPartitarioConto.FORNITORE, dal))
            .thenReturn(new BigDecimal("-70.00"));
        when(righe.findMovimentiAnagrafica(anagraficaId, TipoPartitarioConto.FORNITORE, dal, al))
            .thenReturn(List.of());

        var saldoFornitore = service.partitario(TipoPartitarioConto.FORNITORE, anagraficaId, dal, al);

        assertEquals(1, saldoCliente.size());
        assertEquals(0, saldoCliente.get(0).saldoProgressivo().compareTo(new BigDecimal("100.00")));
        assertEquals(1, saldoFornitore.size());
        assertEquals(0, saldoFornitore.get(0).saldoProgressivo().compareTo(new BigDecimal("-70.00")));
    }

    @Test
    void nonConsenteDiRichiederePartitarioFornitoriPerUnaAnagraficaSoloCliente() {
        Long anagraficaId = 55L;
        when(anagrafiche.findById(anagraficaId))
            .thenReturn(Optional.of(anagrafica(AnagraficaAmministrativa.Ruolo.CLIENTE)));

        assertThrows(org.springframework.web.server.ResponseStatusException.class,
            () -> service.partitario(TipoPartitarioConto.FORNITORE, anagraficaId,
                LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30)));

        verifyNoInteractions(righe);
    }

    private AnagraficaAmministrativa anagrafica(AnagraficaAmministrativa.Ruolo ruolo) {
        AnagraficaAmministrativa anagrafica = new AnagraficaAmministrativa();
        anagrafica.setId(55L);
        anagrafica.setDenominazione("Controparte test");
        anagrafica.setRuolo(ruolo);
        return anagrafica;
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
