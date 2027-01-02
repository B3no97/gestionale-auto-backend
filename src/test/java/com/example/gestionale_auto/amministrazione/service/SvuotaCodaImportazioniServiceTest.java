package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.model.*;
import com.example.gestionale_auto.amministrazione.repository.*;
import com.example.gestionale_auto.iva.repository.ProvaPagamentoDocumentoRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SvuotaCodaImportazioniServiceTest {
    private ImportazioneDocumentaleRepository importazioni;
    private ImportazioneZipBatchRepository batches;
    private ImportazioneZipBatchVoceRepository voci;
    private ImportazioneZipOrphanScanRepository scans;
    private AllegatoAmministrativoRepository allegati;
    private ProvaPagamentoDocumentoRepository prove;
    private StorageDocumentiService storage;
    private ResetAdminAuthorizationService authorization;
    private SvuotaCodaImportazioniService service;

    @BeforeEach void setUp() {
        importazioni = mock(ImportazioneDocumentaleRepository.class);
        batches = mock(ImportazioneZipBatchRepository.class);
        voci = mock(ImportazioneZipBatchVoceRepository.class);
        scans = mock(ImportazioneZipOrphanScanRepository.class);
        allegati = mock(AllegatoAmministrativoRepository.class);
        prove = mock(ProvaPagamentoDocumentoRepository.class);
        storage = mock(StorageDocumentiService.class);
        authorization = mock(ResetAdminAuthorizationService.class);
        service = new SvuotaCodaImportazioniService(importazioni,batches,voci,scans,allegati,prove,storage,authorization);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("vecto-admin","test", java.util.List.of()));
        when(authorization.isAdmin(any())).thenReturn(true);
        when(importazioni.countByStato(any())).thenReturn(0L);
        when(importazioni.count()).thenReturn(0L);
        when(voci.count()).thenReturn(0L);
        when(batches.count()).thenReturn(0L);
        when(scans.count()).thenReturn(0L);
    }
    @AfterEach void clean(){SecurityContextHolder.clearContext();}

    @Test void emptyQueueReturnsNoOpAndDoesNotDeleteAnything() {
        var preview=service.anteprima();
        var result=service.esegui(SvuotaCodaImportazioniService.CONFERMA,preview.previewToken());
        assertEquals("NO_OP",result.esito());
        verifyNoInteractions(storage);
        verify(importazioni,never()).deleteAllInBatch();
        verify(voci,never()).deleteAllInBatch();
    }

    @Test void clearDeletesOnlyQueueRowsAndPreservesDefinitiveStorageReferences() throws Exception {
        ImportazioneDocumentale temporary=new ImportazioneDocumentale();
        temporary.setPercorsoStorage("r2:amministrazione/00000000-0000-0000-0000-000000000001/temp.xml");
        ImportazioneDocumentale definitive=new ImportazioneDocumentale();
        definitive.setDocumentoId(91L);
        definitive.setPercorsoStorage("r2:amministrazione/00000000-0000-0000-0000-000000000002/fattura.xml");
        when(importazioni.countByStato(any())).thenReturn(1L);
        when(importazioni.count()).thenReturn(2L);
        when(importazioni.findAll()).thenReturn(List.of(temporary,definitive));
        var preview=service.anteprima();
        var result=service.esegui(SvuotaCodaImportazioniService.CONFERMA,preview.previewToken());
        assertEquals("COMPLETATO",result.esito());
        assertEquals(1,result.fileStorageEliminati());
        assertEquals(1,result.fileStoragePreservati());
        verify(storage).eliminaStrict(temporary.getPercorsoStorage());
        verify(storage,never()).eliminaStrict(definitive.getPercorsoStorage());
        verify(voci).deleteAllInBatch();
        verify(batches).deleteAllInBatch();
        verify(scans).deleteAllInBatch();
        verify(importazioni).deleteAllInBatch();
    }

    @Test void confirmationPhraseAndAdminAreFailClosed() {
        var preview=service.anteprima();
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
            () -> service.esegui("svuota",preview.previewToken()));
        when(authorization.isAdmin(any())).thenReturn(false);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,service::anteprima);
        verify(importazioni,never()).deleteAllInBatch();
    }

    @Test void stalePreviewIsRejectedWhenCountsChange() {
        var preview=service.anteprima();
        when(importazioni.count()).thenReturn(1L);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
            () -> service.esegui(SvuotaCodaImportazioniService.CONFERMA,preview.previewToken()));
        verify(importazioni,never()).deleteAllInBatch();
    }
}