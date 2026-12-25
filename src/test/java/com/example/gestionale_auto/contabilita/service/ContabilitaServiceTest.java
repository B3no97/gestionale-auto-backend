package com.example.gestionale_auto.contabilita.service;

import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.dto.*;
import com.example.gestionale_auto.contabilita.model.*;
import com.example.gestionale_auto.contabilita.repository.ContoContabileRepository;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.contabilita.repository.PeriodoContabileRepository;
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

class ContabilitaServiceTest {
    private ContoContabileRepository conti;
    private PrimaNotaRepository primaNota;
    private DocumentoAmministrativoRepository documenti;
    private PeriodoContabileRepository periodi;
    private ContabilitaService service;

    @BeforeEach
    void setUp() {
        conti = mock(ContoContabileRepository.class);
        primaNota = mock(PrimaNotaRepository.class);
        documenti = mock(DocumentoAmministrativoRepository.class);
        periodi = mock(PeriodoContabileRepository.class);
        service = new ContabilitaService(conti, primaNota, documenti, periodi);
    }

    @Test
    void nonContabilizzaUnaScritturaNonQuadrata() {
        ContoContabile cassa = conto(1L, "100", true);
        ContoContabile ricavi = conto(2L, "400", true);
        PrimaNota entry = entry(cassa, ricavi, "100.00", "90.00");
        when(primaNota.findWithDetailsById(10L)).thenReturn(Optional.of(entry));

        assertThrows(ResponseStatusException.class, () -> service.contabilizza(10L));
        assertEquals(StatoPrimaNota.BOZZA, entry.getStato());
        verify(primaNota, never()).save(any());
    }

    @Test
    void contabilizzaUnaScritturaQuadrataConAlmenoDueRighe() {
        ContoContabile cassa = conto(1L, "100", true);
        ContoContabile ricavi = conto(2L, "400", true);
        PrimaNota entry = entry(cassa, ricavi, "100.00", "100.00");
        when(primaNota.findWithDetailsById(11L)).thenReturn(Optional.of(entry));
        PeriodoContabile periodo = new PeriodoContabile();
        periodo.setId(2026L);
        periodo.setAnno(2026);
        periodo.setDataInizio(LocalDate.of(2026, 1, 1));
        periodo.setDataFine(LocalDate.of(2026, 12, 31));
        periodo.setStato(StatoPeriodoContabile.APERTO);
        when(periodi.findFirstByDataInizioLessThanEqualAndDataFineGreaterThanEqual(
            entry.getDataRegistrazione(), entry.getDataRegistrazione())).thenReturn(Optional.of(periodo));
        when(primaNota.save(any(PrimaNota.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.contabilizza(11L);

        assertEquals(StatoPrimaNota.CONTABILIZZATA, response.stato());
        assertEquals(0, response.differenza().compareTo(BigDecimal.ZERO));
        assertNotNull(response.contabilizzataIl());
        assertNotNull(response.utenteContabilizzazione());
    }

    @Test
    void rifiutaRigheConDareEAvereEntrambiValorizzati() {
        ContoContabile conto = conto(1L, "100", true);
        when(conti.findById(1L)).thenReturn(Optional.of(conto));
        PrimaNotaRequest request = new PrimaNotaRequest(
            LocalDate.of(2026, 12, 1),
            "Registrazione di prova",
            null,
            OriginePrimaNota.MANUALE,
            null,
            null,
            List.of(
                new RigaPrimaNotaRequest(1L, 1, "Riga errata", new BigDecimal("10.00"), new BigDecimal("10.00")),
                new RigaPrimaNotaRequest(1L, 2, "Contropartita", null, new BigDecimal("10.00"))
            )
        );

        assertThrows(ResponseStatusException.class, () -> service.creaBozza(request));
        verify(primaNota, never()).save(any());
    }

    private ContoContabile conto(Long id, String codice, boolean attivo) {
        ContoContabile conto = new ContoContabile();
        conto.setId(id);
        conto.setCodice(codice);
        conto.setDescrizione("Conto " + codice);
        conto.setClasse(ClasseConto.ATTIVITA);
        conto.setAttivo(attivo);
        conto.setMovimentabile(true);
        return conto;
    }

    private PrimaNota entry(ContoContabile dare, ContoContabile avere, String importoDare, String importoAvere) {
        PrimaNota entry = new PrimaNota();
        entry.setId(10L);
        entry.setDataRegistrazione(LocalDate.of(2026, 12, 1));
        entry.setDescrizione("Registrazione di prova");
        entry.setStato(StatoPrimaNota.BOZZA);
        entry.setUtenteCreazione("test");
        RigaPrimaNota r1 = new RigaPrimaNota();
        r1.setNumeroRiga(1);
        r1.setConto(dare);
        r1.setContoCodiceSnapshot(dare.getCodice());
        r1.setContoDescrizioneSnapshot(dare.getDescrizione());
        r1.setDare(new BigDecimal(importoDare));
        r1.setAvere(BigDecimal.ZERO);
        entry.aggiungiRiga(r1);
        RigaPrimaNota r2 = new RigaPrimaNota();
        r2.setNumeroRiga(2);
        r2.setConto(avere);
        r2.setContoCodiceSnapshot(avere.getCodice());
        r2.setContoDescrizioneSnapshot(avere.getDescrizione());
        r2.setDare(BigDecimal.ZERO);
        r2.setAvere(new BigDecimal(importoAvere));
        entry.aggiungiRiga(r2);
        return entry;
    }
}
