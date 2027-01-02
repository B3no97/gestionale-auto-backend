package com.example.gestionale_auto.amministrazione.controller;

import com.example.gestionale_auto.amministrazione.dto.ConfermaFatturaUnificataRequest;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.service.*;
import com.example.gestionale_auto.iva.dto.RevisioneIvaDocumentoRequest;
import com.example.gestionale_auto.iva.service.ConfermaIvaSingolaService;
import com.example.gestionale_auto.iva.service.RevisioneIvaService;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AmministrazioneControllerUnifiedConfirmationTest {
    private AmministrazioneController controller(CodaImportazioniService coda, ConfermaIvaSingolaService iva) {
        return new AmministrazioneController(
            mock(AmministrazioneService.class),
            mock(ImportazioneDocumentoService.class),
            mock(ImportazioneAutomaticaService.class),
            mock(ImportazioneZipService.class),
            coda,
            mock(CompilazioneManualeAttiService.class),
            iva,
            mock(RevisioneIvaService.class),
            mock(ArchiviazioneDocumentiService.class),
            mock(com.example.gestionale_auto.amministrazione.service.ImportazioneZipBatchService.class),
            mock(com.example.gestionale_auto.amministrazione.service.ImportazioneZipOrphanAuditService.class),
            mock(com.example.gestionale_auto.amministrazione.service.SvuotaCodaImportazioniService.class)
        );
    }

    @Test
    void nonEsponeEndpointDiConfermaMassiva() {
        for (var method : AmministrazioneController.class.getDeclaredMethods()) {
            String mapping = "";
            var post = method.getAnnotation(org.springframework.web.bind.annotation.PostMapping.class);
            if (post != null) mapping = String.join(",", post.value()) + "," + String.join(",", post.path());
            var request = method.getAnnotation(org.springframework.web.bind.annotation.RequestMapping.class);
            if (request != null) mapping += String.join(",", request.value()) + "," + String.join(",", request.path());
            assertFalse(mapping.contains("riepilogo-massivo"), method.getName());
            assertFalse(mapping.contains("conferma-massiva"), method.getName());
            assertFalse(method.getName().toLowerCase().contains("confermamassiva"), method.getName());
        }
    }

    @Test
    void confermaUnificataETransazionaleEPropagaErroreIva() throws Exception {
        CodaImportazioniService coda = mock(CodaImportazioniService.class);
        ConfermaIvaSingolaService iva = mock(ConfermaIvaSingolaService.class);
        DocumentoAmministrativo documento = mock(DocumentoAmministrativo.class);
        when(documento.getId()).thenReturn(41L);
        when(coda.confermaBozzaFatturaUnificata(7L, 3L)).thenReturn(documento);
        when(iva.conferma(eq(41L), any())).thenThrow(new ResponseStatusException(
            org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "IVA non valida"));

        var method = AmministrazioneController.class.getMethod("confermaFatturaUnificata",
            Long.class, ConfermaFatturaUnificataRequest.class);
        assertNotNull(method.getAnnotation(Transactional.class));

        var request = new ConfermaFatturaUnificataRequest(3L,
            new RevisioneIvaDocumentoRequest("ACQUISTO", "verifica sintetica", List.of()), null);
        assertThrows(ResponseStatusException.class,
            () -> controller(coda, iva).confermaFatturaUnificata(7L, request));
        verify(coda).confermaBozzaFatturaUnificata(7L, 3L);
        verify(iva).conferma(eq(41L), any());
    }
}
