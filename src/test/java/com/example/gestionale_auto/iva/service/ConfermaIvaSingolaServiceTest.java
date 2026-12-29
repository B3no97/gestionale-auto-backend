package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.iva.dto.RegistrazioneIvaResponse;
import com.example.gestionale_auto.iva.dto.RevisioneIvaDocumentoRequest;
import com.example.gestionale_auto.iva.model.RegistrazioneIva;
import com.example.gestionale_auto.iva.model.StatoRegistrazioneIva;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ConfermaIvaSingolaServiceTest {
    @Test
    void retryDiRegistrazioneValidataNonDuplicaLaRegistrazione() {
        DocumentoAmministrativoRepository documenti = mock(DocumentoAmministrativoRepository.class);
        RegistrazioneIvaRepository repository = mock(RegistrazioneIvaRepository.class);
        RevisioneIvaService revisione = mock(RevisioneIvaService.class);
        RegistrazioneIvaService registrazioni = mock(RegistrazioneIvaService.class);
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(41L);
        when(documenti.findByIdForUpdate(41L)).thenReturn(Optional.of(documento));
        when(repository.findByDocumentoId(41L)).thenReturn(Optional.of(mock(RegistrazioneIva.class)));
        RegistrazioneIvaResponse validated = new RegistrazioneIvaResponse(
            88L, 41L, "FT-1", LocalDate.of(2026, 12, 1), null, LocalDate.of(2026, 12, 1),
            null, null, null, null, null, StatoRegistrazioneIva.VALIDATA,
            null, List.of(), null, null);
        when(registrazioni.perDocumento(41L)).thenReturn(validated);

        ConfermaIvaSingolaService service = new ConfermaIvaSingolaService(
            documenti, repository, revisione, registrazioni);
        Map<String, Object> result = service.conferma(41L,
            new RevisioneIvaDocumentoRequest("ACQUISTO", "retry", List.of()));

        assertEquals("IVA_CONFERMATA", result.get("stato"));
        assertSame(validated, result.get("registrazione"));
        assertEquals(true, result.get("idempotente"));
        verifyNoInteractions(revisione);
        verify(registrazioni, never()).creaBozzaDaDocumento(anyLong());
        verify(registrazioni, never()).valida(anyLong(), anyString());
    }
}
