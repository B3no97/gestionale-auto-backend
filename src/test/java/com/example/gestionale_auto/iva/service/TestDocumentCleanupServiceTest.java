package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.iva.model.StatoOperazioneMargineIva;
import com.example.gestionale_auto.iva.model.StatoRegistrazioneIva;
import com.example.gestionale_auto.iva.repository.OperazioneMargineIvaRepository;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.contabilita.model.StatoPrimaNota;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TestDocumentCleanupServiceTest {
    @Test
    void archiviaSoloDocumentoTestConAuditSenzaCancellare() throws Exception {
        var documents = mock(DocumentoAmministrativoRepository.class);
        var registrations = mock(RegistrazioneIvaRepository.class);
        var operations = mock(OperazioneMargineIvaRepository.class);
        DocumentoAmministrativo d = new DocumentoAmministrativo();
        d.setId(54L); d.setNumeroDocumento("TEST-IVA-20261226-V1");
        d.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
        d.setDatiEstratti("{\"campiDocumento\":{\"numeroDocumento\":\"TEST-IVA-20261226-V1\"}}");
        when(documents.findByIdForUpdate(54L)).thenReturn(Optional.of(d));
        when(registrations.existsByDocumentoIdAndStatoNotIn(54L,
            java.util.Set.of(StatoRegistrazioneIva.STORNATA, StatoRegistrazioneIva.ANNULLATA))).thenReturn(false);
        when(operations.existsByDocumentoIdAndStatoNot(54L, StatoOperazioneMargineIva.STORNATA)).thenReturn(false);
        when(documents.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var service = new TestDocumentCleanupService(documents, registrations, operations, mock(PrimaNotaRepository.class), new ObjectMapper());
        var result = service.archiviaDocumentoTest(54L, "Pulizia record sintetico di collaudo");

        assertEquals("ARCHIVIATO", result.get("stato"));
        assertEquals(false, result.get("eliminato"));
        assertEquals(DocumentoAmministrativo.Stato.ARCHIVIATO, d.getStato());
        assertEquals(1, new ObjectMapper().readTree(d.getDatiEstratti()).path("auditArchiviazioneTest").size());
        verify(documents).save(d);
    }

    @Test
    void rifiutaDocumentoSenzaEtichettaTestEsplicita() {
        var documents = mock(DocumentoAmministrativoRepository.class);
        DocumentoAmministrativo d = new DocumentoAmministrativo();
        d.setId(54L); d.setNumeroDocumento("FT-2026-001");
        when(documents.findByIdForUpdate(54L)).thenReturn(Optional.of(d));
        var service = new TestDocumentCleanupService(documents,
            mock(RegistrazioneIvaRepository.class), mock(OperazioneMargineIvaRepository.class), mock(PrimaNotaRepository.class), new ObjectMapper());

        assertThrows(ResponseStatusException.class,
            () -> service.archiviaDocumentoTest(54L, "Test"));
        verify(documents, never()).save(any());
    }

    @Test
    void bloccaArchiviazioneSeEsisteRegistrazioneIvaAttiva() {
        var documents = mock(DocumentoAmministrativoRepository.class);
        var registrations = mock(RegistrazioneIvaRepository.class);
        DocumentoAmministrativo d = new DocumentoAmministrativo();
        d.setId(54L); d.setNumeroDocumento("TEST-IVA-20261226-V1");
        d.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
        when(documents.findByIdForUpdate(54L)).thenReturn(Optional.of(d));
        when(registrations.existsByDocumentoIdAndStatoNotIn(54L,
            java.util.Set.of(StatoRegistrazioneIva.STORNATA, StatoRegistrazioneIva.ANNULLATA))).thenReturn(true);
        var service = new TestDocumentCleanupService(documents, registrations,
            mock(OperazioneMargineIvaRepository.class), mock(PrimaNotaRepository.class), new ObjectMapper());

        assertThrows(ResponseStatusException.class,
            () -> service.archiviaDocumentoTest(54L, "Pulizia test"));
        verify(documents, never()).save(any());
    }

    @Test
    void bloccaArchiviazioneSeEsistePrimaNotaInBozzaOContabilizzata() {
        var documents = mock(DocumentoAmministrativoRepository.class);
        var primaNota = mock(PrimaNotaRepository.class);
        DocumentoAmministrativo d = new DocumentoAmministrativo();
        d.setId(54L); d.setNumeroDocumento("TEST-IVA-20261226-V1");
        d.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
        when(documents.findByIdForUpdate(54L)).thenReturn(Optional.of(d));
        when(primaNota.existsByDocumentoIdAndStatoIn(54L,
            java.util.Set.of(StatoPrimaNota.BOZZA, StatoPrimaNota.CONTABILIZZATA))).thenReturn(true);
        var service = new TestDocumentCleanupService(documents,
            mock(RegistrazioneIvaRepository.class), mock(OperazioneMargineIvaRepository.class),
            primaNota, new ObjectMapper());

        assertThrows(ResponseStatusException.class,
            () -> service.archiviaDocumentoTest(54L, "Pulizia record sintetico"));
        verify(documents, never()).save(any());
    }

}
