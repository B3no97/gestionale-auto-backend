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
    void confermaUnificataValidaLaSingolaFatturaAttraversoApprovazioneEsplicita() {
        DocumentoAmministrativoRepository documenti = mock(DocumentoAmministrativoRepository.class);
        RegistrazioneIvaRepository repository = mock(RegistrazioneIvaRepository.class);
        RevisioneIvaService revisione = mock(RevisioneIvaService.class);
        RegistrazioneIvaService registrazioni = mock(RegistrazioneIvaService.class);
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(42L);
        when(documenti.findByIdForUpdate(42L)).thenReturn(Optional.of(documento));
        when(repository.findByDocumentoId(42L)).thenReturn(Optional.empty());
        when(revisione.conferma(eq(42L), any())).thenReturn(Map.of("stato", "CONFERMATA"));
        RegistrazioneIvaResponse draft = new RegistrazioneIvaResponse(
            89L, 42L, "FT-2", LocalDate.of(2026, 12, 2), null, LocalDate.of(2026, 12, 2),
            null, null, null, null, null, StatoRegistrazioneIva.DA_VERIFICARE,
            null, List.of(), null, null);
        RegistrazioneIvaResponse validated = new RegistrazioneIvaResponse(
            89L, 42L, "FT-2", LocalDate.of(2026, 12, 2), null, LocalDate.of(2026, 12, 2),
            null, null, null, null, null, StatoRegistrazioneIva.VALIDATA,
            null, List.of(), null, null);
        when(registrazioni.creaBozzaDaDocumento(42L)).thenReturn(draft);
        when(registrazioni.validaDaConfermaSingola(89L, "Conferma IVA singola da revisione fattura"))
            .thenReturn(validated);

        ConfermaIvaSingolaService service = new ConfermaIvaSingolaService(
            documenti, repository, revisione, registrazioni);
        Map<String, Object> result = service.conferma(42L,
            new RevisioneIvaDocumentoRequest("ACQUISTO", null, List.of(), LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 4)));

        assertSame(validated, result.get("registrazione"));
        assertEquals(false, result.get("idempotente"));
        verify(registrazioni, times(1)).creaBozzaDaDocumento(42L);
        verify(registrazioni, times(1)).applicaDateDaConfermaSingola(89L, LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 4));
        verify(registrazioni, times(1)).validaDaConfermaSingola(89L, "Conferma IVA singola da revisione fattura");
        verify(registrazioni, never()).valida(anyLong(), anyString());
    }

    @Test
    void retryRiprendeUnaBozzaIvaEsistenteSenzaCrearneUnaSeconda() {
        DocumentoAmministrativoRepository documenti = mock(DocumentoAmministrativoRepository.class);
        RegistrazioneIvaRepository repository = mock(RegistrazioneIvaRepository.class);
        RevisioneIvaService revisione = mock(RevisioneIvaService.class);
        RegistrazioneIvaService registrazioni = mock(RegistrazioneIvaService.class);
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(43L);
        when(documenti.findByIdForUpdate(43L)).thenReturn(Optional.of(documento));
        when(repository.findByDocumentoId(43L)).thenReturn(Optional.of(mock(RegistrazioneIva.class)));
        RegistrazioneIvaResponse draft = new RegistrazioneIvaResponse(
            90L, 43L, "FT-3", LocalDate.of(2026, 12, 3), null, LocalDate.of(2026, 12, 3),
            null, null, null, null, null, StatoRegistrazioneIva.DA_VERIFICARE,
            null, List.of(), null, null);
        RegistrazioneIvaResponse validated = new RegistrazioneIvaResponse(
            90L, 43L, "FT-3", LocalDate.of(2026, 12, 3), null, LocalDate.of(2026, 12, 3),
            null, null, null, null, null, StatoRegistrazioneIva.VALIDATA,
            null, List.of(), null, null);
        when(registrazioni.perDocumento(43L)).thenReturn(draft);
        when(revisione.conferma(eq(43L), any())).thenReturn(Map.of("stato", "CONFERMATA_STAGING"));
        when(registrazioni.validaDaConfermaSingola(90L, "Ripresa conferma IVA singola dopo tentativo interrotto"))
            .thenReturn(validated);

        ConfermaIvaSingolaService service = new ConfermaIvaSingolaService(
            documenti, repository, revisione, registrazioni);
        Map<String, Object> result = service.conferma(43L,
            new RevisioneIvaDocumentoRequest("ACQUISTO", null, List.of(),
                LocalDate.of(2026, 12, 4), LocalDate.of(2026, 12, 5)));

        assertSame(validated, result.get("registrazione"));
        assertEquals(true, result.get("idempotente"));
        assertEquals(true, result.get("ripresa"));
        verify(registrazioni, never()).creaBozzaDaDocumento(43L);
        verify(registrazioni).applicaDateDaConfermaSingola(90L,
            LocalDate.of(2026, 12, 4), LocalDate.of(2026, 12, 5));
    }

    @Test
    void retryDiRegistrazioneAnnullataRestituisceConflittoSpecificoSenzaModifiche() {
        DocumentoAmministrativoRepository documenti = mock(DocumentoAmministrativoRepository.class);
        RegistrazioneIvaRepository repository = mock(RegistrazioneIvaRepository.class);
        RevisioneIvaService revisione = mock(RevisioneIvaService.class);
        RegistrazioneIvaService registrazioni = mock(RegistrazioneIvaService.class);
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(44L);
        when(documenti.findByIdForUpdate(44L)).thenReturn(Optional.of(documento));
        when(repository.findByDocumentoId(44L)).thenReturn(Optional.of(mock(RegistrazioneIva.class)));
        RegistrazioneIvaResponse annullata = new RegistrazioneIvaResponse(
            91L, 44L, "FT-4", LocalDate.of(2026, 12, 4), null, LocalDate.of(2026, 12, 4),
            null, null, null, null, null, StatoRegistrazioneIva.ANNULLATA,
            null, List.of(), null, null);
        when(registrazioni.perDocumento(44L)).thenReturn(annullata);

        ConfermaIvaSingolaService service = new ConfermaIvaSingolaService(
            documenti, repository, revisione, registrazioni);
        var error = assertThrows(org.springframework.web.server.ResponseStatusException.class,
            () -> service.conferma(44L, new RevisioneIvaDocumentoRequest("ACQUISTO", "retry", List.of())));

        assertEquals(409, error.getStatusCode().value());
        assertTrue(error.getReason().contains("non è riprendibile"));
        verifyNoInteractions(revisione);
        verify(registrazioni, never()).creaBozzaDaDocumento(anyLong());
        verify(registrazioni, never()).validaDaConfermaSingola(anyLong(), anyString());
    }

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
