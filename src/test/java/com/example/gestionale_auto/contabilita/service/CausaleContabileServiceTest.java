package com.example.gestionale_auto.contabilita.service;

import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.AnagraficaAmministrativaRepository;
import com.example.gestionale_auto.contabilita.dto.*;
import com.example.gestionale_auto.contabilita.model.*;
import com.example.gestionale_auto.contabilita.repository.CausaleContabileRepository;
import com.example.gestionale_auto.contabilita.repository.ContoContabileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CausaleContabileServiceTest {
    private CausaleContabileRepository causali;
    private ContoContabileRepository conti;
    private AnagraficaAmministrativaRepository anagrafiche;
    private CausaleContabileService service;

    @BeforeEach
    void setUp() {
        causali = mock(CausaleContabileRepository.class);
        conti = mock(ContoContabileRepository.class);
        anagrafiche = mock(AnagraficaAmministrativaRepository.class);
        service = new CausaleContabileService(causali, conti, anagrafiche);
    }

    @Test
    void creaUnaCausaleConRigheEContiValidi() {
        when(causali.findByCodiceIgnoreCase("ACQ-GEN")).thenReturn(Optional.empty());
        when(conti.findById(1L)).thenReturn(Optional.of(conto(1L, TipoPartitarioConto.NESSUNO)));
        when(conti.findById(2L)).thenReturn(Optional.of(conto(2L, TipoPartitarioConto.NESSUNO)));
        when(causali.save(any(CausaleContabile.class))).thenAnswer(invocation -> {
            CausaleContabile causale = invocation.getArgument(0);
            causale.setId(10L);
            return causale;
        });

        CausaleContabileResponse response = service.crea(request(
            riga(1, 1L, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.DARE, false),
            riga(2, 2L, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.AVERE, false)));

        assertEquals(10L, response.id());
        assertEquals("ACQ-GEN", response.codice());
        assertEquals(1, response.versione());
        assertEquals(2, response.righe().size());
        verify(causali).save(any(CausaleContabile.class));
    }

    @Test
    void rifiutaUnCodiceCausaleGiaPresente() {
        when(causali.findByCodiceIgnoreCase("ACQ-GEN")).thenReturn(Optional.of(new CausaleContabile()));

        assertThrows(ResponseStatusException.class, () -> service.crea(request(
            riga(1, 1L, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.DARE, false),
            riga(2, 2L, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.AVERE, false))));

        verify(causali, never()).save(any(CausaleContabile.class));
    }

    @Test
    void richiedeLaContropartePerUnContoDiPartitario() {
        when(causali.findByCodiceIgnoreCase("ACQ-GEN")).thenReturn(Optional.empty());
        when(conti.findById(1L)).thenReturn(Optional.of(conto(1L, TipoPartitarioConto.FORNITORE)));
        when(conti.findById(2L)).thenReturn(Optional.of(conto(2L, TipoPartitarioConto.NESSUNO)));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class, () -> service.crea(request(
            riga(1, 1L, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.DARE, false),
            riga(2, 2L, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.AVERE, false))));

        assertEquals(422, exception.getStatusCode().value());
        verify(causali, never()).save(any(CausaleContabile.class));
    }

    @Test
    void nonPermetteDiUsareContiDisattivatiONonMovimentabili() {
        ContoContabile gruppo = conto(1L, TipoPartitarioConto.NESSUNO);
        gruppo.setMovimentabile(false);
        when(causali.findByCodiceIgnoreCase("ACQ-GEN")).thenReturn(Optional.empty());
        when(conti.findById(1L)).thenReturn(Optional.of(gruppo));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class, () -> service.crea(request(
            riga(1, 1L, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.DARE, false),
            riga(2, 1L, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.AVERE, false))));

        assertEquals(422, exception.getStatusCode().value());
        verify(causali, never()).save(any(CausaleContabile.class));
    }

    @Test
    void collegaUnaCausaleAllaControparteSpecificata() {
        AnagraficaAmministrativa fornitore = new AnagraficaAmministrativa();
        fornitore.setId(99L);
        fornitore.setDenominazione("Fornitore ricorrente");
        fornitore.setRuolo(AnagraficaAmministrativa.Ruolo.FORNITORE);
        when(causali.findByCodiceIgnoreCase("ACQ-GEN")).thenReturn(Optional.empty());
        when(anagrafiche.findById(99L)).thenReturn(Optional.of(fornitore));
        when(conti.findById(1L)).thenReturn(Optional.of(conto(1L, TipoPartitarioConto.NESSUNO)));
        when(conti.findById(2L)).thenReturn(Optional.of(conto(2L, TipoPartitarioConto.NESSUNO)));
        when(causali.save(any(CausaleContabile.class))).thenAnswer(invocation -> {
            CausaleContabile entity = invocation.getArgument(0);
            entity.setId(10L);
            return entity;
        });

        CausaleContabileRequest request = new CausaleContabileRequest(
            "ACQ-GEN", "Acquisto generico", DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,
            true, List.of(
                riga(1, 1L, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.DARE, false),
                riga(2, 2L, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.AVERE, false)
            ), 99L);

        CausaleContabileResponse response = service.crea(request);

        assertEquals(99L, response.anagraficaId());
        assertEquals("Fornitore ricorrente", response.anagraficaDenominazione());
    }

    @Test
    void abilitaAutocontabilizzazioneSoloPerControparteSpecificata() {
        AnagraficaAmministrativa fornitore = new AnagraficaAmministrativa();
        fornitore.setId(99L);
        fornitore.setDenominazione("Fornitore ricorrente");
        fornitore.setRuolo(AnagraficaAmministrativa.Ruolo.FORNITORE);
        when(causali.findByCodiceIgnoreCase("ACQ-GEN")).thenReturn(Optional.empty());
        when(anagrafiche.findById(99L)).thenReturn(Optional.of(fornitore));
        when(conti.findById(1L)).thenReturn(Optional.of(conto(1L, TipoPartitarioConto.NESSUNO)));
        when(conti.findById(2L)).thenReturn(Optional.of(conto(2L, TipoPartitarioConto.NESSUNO)));
        when(causali.save(any(CausaleContabile.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CausaleContabileRequest request = new CausaleContabileRequest(
            "ACQ-GEN", "Acquisto ricorrente", DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,
            true, List.of(
                riga(1, 1L, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.DARE, false),
                riga(2, 2L, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.AVERE, false)
            ), 99L, true);

        CausaleContabileResponse response = service.crea(request);

        assertTrue(response.autocontabilizza());
    }

    @Test
    void nonConsenteAutocontabilizzazioneSuCausaleGenerica() {
        when(causali.findByCodiceIgnoreCase("ACQ-GEN")).thenReturn(Optional.empty());
        when(conti.findById(1L)).thenReturn(Optional.of(conto(1L, TipoPartitarioConto.NESSUNO)));
        when(conti.findById(2L)).thenReturn(Optional.of(conto(2L, TipoPartitarioConto.NESSUNO)));

        CausaleContabileRequest request = new CausaleContabileRequest(
            "ACQ-GEN", "Acquisto generico", DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,
            true, List.of(
                riga(1, 1L, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.DARE, false),
                riga(2, 2L, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.AVERE, false)
            ), null, true);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class, () -> service.crea(request));

        assertEquals(422, exception.getStatusCode().value());
        verify(causali, never()).save(any(CausaleContabile.class));
    }

    @Test
    void incrementaLaVersioneQuandoLaCausaleVieneModificata() {
        CausaleContabile esistente = new CausaleContabile();
        esistente.setId(10L);
        esistente.setCodice("ACQ-GEN");
        esistente.setDescrizione("Acquisto generico");
        esistente.setTipoDocumento(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        esistente.setAttiva(true);
        esistente.setVersione(3);
        when(causali.findById(10L)).thenReturn(Optional.of(esistente));
        when(causali.findByCodiceIgnoreCase("ACQ-GEN")).thenReturn(Optional.of(esistente));
        when(conti.findById(1L)).thenReturn(Optional.of(conto(1L, TipoPartitarioConto.NESSUNO)));
        when(conti.findById(2L)).thenReturn(Optional.of(conto(2L, TipoPartitarioConto.NESSUNO)));
        when(causali.save(any(CausaleContabile.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CausaleContabileResponse response = service.aggiorna(10L, request(
            riga(1, 1L, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.DARE, false),
            riga(2, 2L, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.AVERE, false)));

        assertEquals(4, response.versione());
        verify(causali).save(esistente);
    }

    private CausaleContabileRequest request(RigaCausaleContabileRequest... righe) {
        return new CausaleContabileRequest("ACQ-GEN", "Acquisto generico",
            DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO, true, List.of(righe));
    }

    private RigaCausaleContabileRequest riga(int numero, Long contoId,
            FonteImportoContabile fonte, VersoContabile verso, boolean associaAnagrafica) {
        return new RigaCausaleContabileRequest(numero, contoId, fonte, verso,
            "Riga " + numero, associaAnagrafica);
    }

    private ContoContabile conto(Long id, TipoPartitarioConto tipo) {
        ContoContabile conto = new ContoContabile();
        conto.setId(id);
        conto.setCodice("C" + id);
        conto.setDescrizione("Conto " + id);
        conto.setClasse(ClasseConto.ATTIVITA);
        conto.setTipoPartitario(tipo);
        conto.setMovimentabile(true);
        conto.setAttivo(true);
        return conto;
    }
}
