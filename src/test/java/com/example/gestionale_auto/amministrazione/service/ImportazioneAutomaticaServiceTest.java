package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ImportazioneConfermaRequest;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.contabilita.dto.PrimaNotaResponse;
import com.example.gestionale_auto.contabilita.dto.PropostaContabileAutomaticaResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ImportazioneAutomaticaServiceTest {
    private final ImportazioneTransazioniService transazioni = mock(ImportazioneTransazioniService.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final ImportazioneAutomaticaService service = new ImportazioneAutomaticaService(transazioni, mapper);

    @Test
    void generaLaPropostaContabileDopoAverAcquisitoIlDocumento() {
        DocumentoAmministrativo documento = documento();
        when(transazioni.acquisisci(any(ImportazioneConfermaRequest.class))).thenReturn(documento);
        when(transazioni.caricaDocumento(42L)).thenReturn(documento);
        when(transazioni.generaProposta(42L)).thenReturn(proposta(99L, false));
        when(transazioni.salvaDatiEstratti(eq(42L), anyString())).thenAnswer(i -> {
            documento.setDatiEstratti(i.getArgument(1));
            return documento;
        });

        DocumentoAmministrativo risultato = service.conferma(new ImportazioneConfermaRequest(null, null));

        verify(transazioni).acquisisci(any(ImportazioneConfermaRequest.class));
        verify(transazioni).generaProposta(42L);
        assertEquals("BOZZA_GENERATA", leggi(risultato).path("automazioneContabile").path("stato").asText());
        assertEquals(99L, leggi(risultato).path("automazioneContabile").path("primaNotaId").asLong());
        verify(transazioni, times(2)).salvaDatiEstratti(eq(42L), anyString());
    }

    @Test
    void conservaIlDocumentoERegistraLaMotivazioneSeFallisceLaGenerazioneDellaProposta() {
        DocumentoAmministrativo documento = documento();
        when(transazioni.acquisisci(any(ImportazioneConfermaRequest.class))).thenReturn(documento);
        when(transazioni.caricaDocumento(42L)).thenReturn(documento);
        when(transazioni.generaProposta(42L)).thenThrow(
            new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Causale non configurata"));
        when(transazioni.salvaDatiEstratti(eq(42L), anyString())).thenAnswer(i -> {
            documento.setDatiEstratti(i.getArgument(1));
            return documento;
        });

        DocumentoAmministrativo risultato = service.conferma(new ImportazioneConfermaRequest(null, null));

        assertEquals(42L, risultato.getId());
        assertEquals("DA_VERIFICARE", leggi(risultato).path("automazioneContabile").path("stato").asText());
        assertTrue(leggi(risultato).path("automazioneContabile").path("motivazione").asText()
            .contains("Causale non configurata"));
        verify(transazioni, never()).contabilizza(anyLong());
    }

    @Test
    void conservaLaBozzaERegistraLaMotivazioneSeFallisceLaContabilizzazione() {
        DocumentoAmministrativo documento = documento();
        when(transazioni.acquisisci(any(ImportazioneConfermaRequest.class))).thenReturn(documento);
        when(transazioni.caricaDocumento(42L)).thenReturn(documento);
        when(transazioni.generaProposta(42L)).thenReturn(proposta(99L, true));
        when(transazioni.contabilizza(99L)).thenThrow(
            new ResponseStatusException(HttpStatus.CONFLICT, "Periodo contabile chiuso"));
        when(transazioni.salvaDatiEstratti(eq(42L), anyString())).thenAnswer(i -> {
            documento.setDatiEstratti(i.getArgument(1));
            return documento;
        });

        DocumentoAmministrativo risultato = service.conferma(new ImportazioneConfermaRequest(null, null));

        assertEquals("DA_VERIFICARE", leggi(risultato).path("automazioneContabile").path("stato").asText());
        assertEquals(99L, leggi(risultato).path("automazioneContabile").path("primaNotaId").asLong());
        assertTrue(leggi(risultato).path("automazioneContabile").path("motivazione").asText()
            .contains("Periodo contabile chiuso"));
    }

    @Test
    void contabilizzaQuandoLaCausaleLoAutorizza() {
        DocumentoAmministrativo documento = documento();
        when(transazioni.acquisisci(any(ImportazioneConfermaRequest.class))).thenReturn(documento);
        when(transazioni.caricaDocumento(42L)).thenReturn(documento);
        when(transazioni.generaProposta(42L)).thenReturn(proposta(99L, true));
        when(transazioni.contabilizza(99L)).thenReturn(primaNota(99L));
        when(transazioni.salvaDatiEstratti(eq(42L), anyString())).thenAnswer(i -> {
            documento.setDatiEstratti(i.getArgument(1));
            return documento;
        });

        DocumentoAmministrativo risultato = service.conferma(new ImportazioneConfermaRequest(null, null));

        assertEquals("CONTABILIZZATA", leggi(risultato).path("automazioneContabile").path("stato").asText());
        verify(transazioni).contabilizza(99L);
    }

    @Test
    void riprovaUnaBozzaEsistenteSenzaCambiareIlDocumentoAcquisito() {
        DocumentoAmministrativo documento = documento();
        documento.setDatiEstratti("""
            {"campiDocumento":{"numero":"1/2026"},"automazioneContabile":{"stato":"DA_VERIFICARE","primaNotaId":99}}
            """);
        when(transazioni.caricaDocumento(42L)).thenReturn(documento);
        when(transazioni.generaProposta(42L)).thenReturn(proposta(99L, true));
        when(transazioni.contabilizza(99L)).thenReturn(primaNota(99L));
        when(transazioni.salvaDatiEstratti(eq(42L), anyString())).thenAnswer(i -> {
            documento.setDatiEstratti(i.getArgument(1));
            return documento;
        });

        DocumentoAmministrativo risultato = service.riprova(42L);

        assertEquals(42L, risultato.getId());
        assertEquals("CONTABILIZZATA", leggi(risultato).path("automazioneContabile").path("stato").asText());
        verify(transazioni, never()).acquisisci(any(ImportazioneConfermaRequest.class));
        verify(transazioni).generaProposta(42L);
        verify(transazioni).contabilizza(99L);
    }

    @Test
    void nonConsenteDiRiacquisireUnDocumentoGiaInStatoDiversoDaDaVerificare() {
        DocumentoAmministrativo documento = documento();
        documento.setDatiEstratti("""
            {"automazioneContabile":{"stato":"CONTABILIZZATA"}}
            """);
        when(transazioni.caricaDocumento(42L)).thenReturn(documento);

        assertThrows(ResponseStatusException.class, () -> service.riprova(42L));
        verify(transazioni, never()).generaProposta(anyLong());
    }

    private PropostaContabileAutomaticaResponse proposta(Long id, boolean autocontabilizza) {
        return new PropostaContabileAutomaticaResponse(
            7L, "ACQ-SPECIFICA", 2, new BigDecimal("100.00"), "Controparte verificata",
            primaNota(id), autocontabilizza);
    }

    private PrimaNotaResponse primaNota(Long id) {
        return new PrimaNotaResponse(id, LocalDate.of(2026, 12, 1), "Fattura", 42L, "1/2026",
            null, null, null, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            null, null, null, null, null, null, null, null, null, List.of());
    }

    private DocumentoAmministrativo documento() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(42L);
        documento.setDatiEstratti("{\"campiDocumento\":{\"numero\":\"1/2026\"}}");
        return documento;
    }

    private JsonNode leggi(DocumentoAmministrativo documento) {
        try {
            return mapper.readTree(documento.getDatiEstratti());
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
