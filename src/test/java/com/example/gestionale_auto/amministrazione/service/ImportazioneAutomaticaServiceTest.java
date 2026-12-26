package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ImportazioneConfermaRequest;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.dto.PrimaNotaResponse;
import com.example.gestionale_auto.contabilita.dto.PropostaContabileAutomaticaResponse;
import com.example.gestionale_auto.contabilita.service.PropostaContabileService;
import com.example.gestionale_auto.contabilita.service.ContabilitaService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ImportazioneAutomaticaServiceTest {
    private final ImportazioneDocumentoService importazione = mock(ImportazioneDocumentoService.class);
    private final PropostaContabileService proposte = mock(PropostaContabileService.class);
    private final ContabilitaService contabilita = mock(ContabilitaService.class);
    private final DocumentoAmministrativoRepository documenti = mock(DocumentoAmministrativoRepository.class);
    private final ImportazioneAutomaticaService service =
        new ImportazioneAutomaticaService(importazione, proposte, contabilita, documenti, new ObjectMapper());

    @Test
    void generaLaPropostaContabileSenzaRichiedereUnAzioneSeparata() {
        DocumentoAmministrativo documento = documento();
        when(importazione.conferma(any(ImportazioneConfermaRequest.class))).thenReturn(documento);
        when(proposte.generaBozzaAutomatica(42L)).thenReturn(new PropostaContabileAutomaticaResponse(
            7L, "ACQ-GENERICA", 2, new BigDecimal("85.00"), "Regola generica",
            new PrimaNotaResponse(99L, LocalDate.of(2026, 12, 1), "Fattura", 42L, "1/2026",
                null, null, null, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                null, null, null, null, null, null, null, null, null, List.of())));
        when(documenti.save(any(DocumentoAmministrativo.class))).thenAnswer(i -> i.getArgument(0));

        DocumentoAmministrativo risultato = service.conferma(new ImportazioneConfermaRequest(null, null));

        verify(proposte).generaBozzaAutomatica(42L);
        assertEquals("BOZZA_GENERATA", leggi(risultato).path("automazioneContabile").path("stato").asText());
        assertEquals(99L, leggi(risultato).path("automazioneContabile").path("primaNotaId").asLong());
        verify(documenti).save(documento);
    }

    @Test
    void conservaIlDocumentoERegistraEccezioneQuandoMancaUnaRegola() {
        DocumentoAmministrativo documento = documento();
        when(importazione.conferma(any(ImportazioneConfermaRequest.class))).thenReturn(documento);
        when(proposte.generaBozzaAutomatica(42L)).thenThrow(
            new ResponseStatusException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "Causale non configurata"));
        when(documenti.save(any(DocumentoAmministrativo.class))).thenAnswer(i -> i.getArgument(0));

        DocumentoAmministrativo risultato = service.conferma(new ImportazioneConfermaRequest(null, null));

        assertEquals("DA_VERIFICARE", leggi(risultato).path("automazioneContabile").path("stato").asText());
        assertTrue(leggi(risultato).path("automazioneContabile").path("motivazione").asText().contains("Causale non configurata"));
        verify(documenti).save(documento);
    }

    @Test
    void nonAutocontabilizzaSeLaDirezioneNonEConfermata() {
        DocumentoAmministrativo documento = documento();
        when(importazione.conferma(any(ImportazioneConfermaRequest.class))).thenReturn(documento);
        when(proposte.generaBozzaAutomatica(42L)).thenThrow(
            new ResponseStatusException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY,
                "Direzione del documento non confermata o anomala"));
        when(documenti.save(any(DocumentoAmministrativo.class))).thenAnswer(i -> i.getArgument(0));

        DocumentoAmministrativo risultato = service.conferma(new ImportazioneConfermaRequest(null, null));

        verify(proposte).generaBozzaAutomatica(42L);
        verify(contabilita, never()).contabilizza(any());
        assertEquals("DA_VERIFICARE", leggi(risultato).path("automazioneContabile").path("stato").asText());
        assertTrue(leggi(risultato).path("automazioneContabile").path("motivazione").asText()
            .contains("Direzione del documento non confermata"));
    }

    @Test
    void contabilizzaAutomaticamenteQuandoLaCausaleSpecificataLoAutorizza() {
        DocumentoAmministrativo documento = documento();
        PrimaNotaResponse bozza = primaNota();
        when(importazione.conferma(any(ImportazioneConfermaRequest.class))).thenReturn(documento);
        when(proposte.generaBozzaAutomatica(42L)).thenReturn(new PropostaContabileAutomaticaResponse(
            7L, "ACQ-SPECIFICA", 2, new BigDecimal("100.00"), "Controparte verificata", bozza, true));
        when(contabilita.contabilizza(99L)).thenReturn(bozza);
        when(documenti.save(any(DocumentoAmministrativo.class))).thenAnswer(i -> i.getArgument(0));

        DocumentoAmministrativo risultato = service.conferma(new ImportazioneConfermaRequest(null, null));

        verify(contabilita).contabilizza(99L);
        assertEquals("CONTABILIZZATA", leggi(risultato).path("automazioneContabile").path("stato").asText());
        assertTrue(leggi(risultato).path("automazioneContabile").path("autocontabilizzata").asBoolean());
    }

    @Test
    void conservaLaBozzaQuandoFallisceLaContabilizzazioneAutomatica() {
        DocumentoAmministrativo documento = documento();
        PrimaNotaResponse bozza = primaNota();
        when(importazione.conferma(any(ImportazioneConfermaRequest.class))).thenReturn(documento);
        when(proposte.generaBozzaAutomatica(42L)).thenReturn(new PropostaContabileAutomaticaResponse(
            7L, "ACQ-SPECIFICA", 2, new BigDecimal("100.00"), "Controparte verificata", bozza, true));
        when(contabilita.contabilizza(99L)).thenThrow(
            new ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT, "Periodo contabile chiuso"));
        when(documenti.save(any(DocumentoAmministrativo.class))).thenAnswer(i -> i.getArgument(0));

        DocumentoAmministrativo risultato = service.conferma(new ImportazioneConfermaRequest(null, null));

        verify(contabilita).contabilizza(99L);
        assertEquals("DA_VERIFICARE", leggi(risultato).path("automazioneContabile").path("stato").asText());
        assertEquals(99L, leggi(risultato).path("automazioneContabile").path("primaNotaId").asLong());
        assertTrue(leggi(risultato).path("automazioneContabile").path("autocontabilizzazioneRichiesta").asBoolean());
    }

    private PrimaNotaResponse primaNota() {
        return new PrimaNotaResponse(99L, LocalDate.of(2026, 12, 1), "Fattura", 42L, "1/2026",
            null, null, null, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            null, null, null, null, null, null, null, null, null, List.of());
    }

    private DocumentoAmministrativo documento() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(42L);
        documento.setDatiEstratti("{\"campiDocumento\":{\"numero\":\"1/2026\"}}");
        return documento;
    }

    private com.fasterxml.jackson.databind.JsonNode leggi(DocumentoAmministrativo documento) {
        try {
            return new ObjectMapper().readTree(documento.getDatiEstratti());
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
