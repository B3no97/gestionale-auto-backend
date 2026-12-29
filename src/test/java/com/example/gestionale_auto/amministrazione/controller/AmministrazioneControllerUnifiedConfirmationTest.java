package com.example.gestionale_auto.amministrazione.controller;

import com.example.gestionale_auto.amministrazione.dto.ConfermaFatturaUnificataRequest;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneConfermaBozzaRequest;
import com.example.gestionale_auto.amministrazione.service.*;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.service.StorageDocumentiService;
import com.example.gestionale_auto.amministrazione.repository.ImportazioneDocumentaleRepository;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.iva.dto.RegistrazioneIvaResponse;
import com.example.gestionale_auto.iva.dto.RigaRegistrazioneIvaResponse;
import com.example.gestionale_auto.iva.model.RegistrazioneIva;
import com.example.gestionale_auto.iva.model.StatoRegistrazioneIva;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.proxy.LazyInitializer;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Instant;
import java.util.Map;
import com.example.gestionale_auto.iva.dto.RevisioneIvaDocumentoRequest;
import com.example.gestionale_auto.iva.service.ConfermaIvaSingolaService;
import com.example.gestionale_auto.iva.service.RevisioneIvaService;
import com.example.gestionale_auto.iva.service.RegistrazioneIvaService;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AmministrazioneControllerUnifiedConfirmationTest {
    private AmministrazioneController controller(CodaImportazioniService coda, ConfermaIvaSingolaService iva) {
        return new AmministrazioneController(
            mock(AmministrazioneService.class),
            mock(ImportazioneDocumentoService.class),
            mock(ImportazioneAutomaticaService.class),
            mock(ImportazioneZipService.class),
            coda,
            iva,
            mock(com.example.gestionale_auto.iva.service.RevisioneIvaService.class),
            mock(CompilazioneManualeAttiService.class),
            mock(ConfermaMassivaImportazioniService.class),
            mock(ArchiviazioneDocumentiService.class)
        );
    }

    @Test
    void confermaUnificataETransazionaleEPropagaErroreIvaDopoDocumento() throws Exception {
        CodaImportazioniService coda = mock(CodaImportazioniService.class);
        ConfermaIvaSingolaService iva = mock(ConfermaIvaSingolaService.class);
        DocumentoAmministrativo documento = mock(DocumentoAmministrativo.class);
        when(documento.getId()).thenReturn(41L);
        when(coda.confermaBozzaFattura(7L, 3L)).thenReturn(documento);
        when(iva.conferma(eq(41L), any())).thenThrow(new ResponseStatusException(
            org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "IVA non valida"));

        var method = AmministrazioneController.class.getMethod("confermaFatturaUnificata",
            Long.class, ConfermaFatturaUnificataRequest.class);
        assertNotNull(method.getAnnotation(Transactional.class));

        var request = new ConfermaFatturaUnificataRequest(3L,
            new RevisioneIvaDocumentoRequest("ACQUISTO", "verifica sintetica", List.of()), null);
        assertThrows(ResponseStatusException.class,
            () -> controller(coda, iva).confermaFatturaUnificata(7L, request));
        verify(coda).confermaBozzaFattura(7L, 3L);
        verify(iva).conferma(eq(41L), any());
    }


    @Test
    void mockMvcSerializzaDtoConAnagraficaHibernateProxyESameRetryIdempotente() throws Exception {
        CodaImportazioniService coda = mock(CodaImportazioniService.class);
        ConfermaIvaSingolaService iva = mock(ConfermaIvaSingolaService.class);
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(41L);
        documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        documento.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
        documento.setNumeroDocumento("SINT-2026-001");
        documento.setDataDocumento(LocalDate.of(2026, 12, 28));
        documento.setImponibile(new BigDecimal("100.00"));
        documento.setImposta(new BigDecimal("22.00"));
        documento.setTotale(new BigDecimal("122.00"));

        AnagraficaAmministrativa proxy = mock(AnagraficaAmministrativa.class,
            withSettings().extraInterfaces(HibernateProxy.class));
        when(proxy.getId()).thenReturn(9L);
        LazyInitializer initializer = mock(LazyInitializer.class);
        when(((HibernateProxy) proxy).getHibernateLazyInitializer()).thenReturn(initializer);
        when(initializer.getIdentifier()).thenReturn(9L);
        documento.setAnagrafica(proxy);

        when(coda.confermaBozzaFattura(7L, 3L)).thenReturn(documento);
        RegistrazioneIvaResponse registrazione = new RegistrazioneIvaResponse(
            88L, 41L, "SINT-2026-001", LocalDate.of(2026, 12, 28),
            RegistrazioneIva.Direzione.ACQUISTO, LocalDate.of(2026, 12, 28),
            "ACQUISTI", 2026, 12L, "TD01", "EUR", StatoRegistrazioneIva.VALIDATA,
            null, List.of(new RigaRegistrazioneIvaResponse(1L, 1, new BigDecimal("22"), null,
                new BigDecimal("100.00"), new BigDecimal("22.00"), null, null, null, null, null)),
            Instant.parse("2026-12-28T10:00:00Z"), Instant.parse("2026-12-28T10:00:00Z"));
        when(iva.conferma(eq(41L), any())).thenReturn(
            Map.of("stato", "IVA_CONFERMATA", "registrazione", registrazione, "idempotente", false),
            Map.of("stato", "IVA_CONFERMATA", "registrazione", registrazione, "idempotente", true));

        MockMvc mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders
            .standaloneSetup(controller(coda, iva)).build();
        String body = """
            {"versioneAttesa":3,"decisioneIva":{"direzione":"ACQUISTO","motivo":"test sintetico","righe":[]}}
            """;
        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/amministrazione/importazioni/7/conferma-unificata")
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentoId").value(41))
                .andExpect(jsonPath("$.stato").value("FATTURA_CONFERMATA"))
                .andExpect(jsonPath("$.statoDocumento").value("REGISTRATO"))
                .andExpect(jsonPath("$.numeroDocumento").value("SINT-2026-001"))
                .andExpect(jsonPath("$.dataDocumento[0]").value(2026))
                .andExpect(jsonPath("$.dataDocumento[1]").value(12))
                .andExpect(jsonPath("$.dataDocumento[2]").value(28))
                .andExpect(jsonPath("$.imponibile").value(100.0))
                .andExpect(jsonPath("$.imposta").value(22.0))
                .andExpect(jsonPath("$.totale").value(122.0))
                .andExpect(jsonPath("$.anagraficaId").value(9))
                .andExpect(jsonPath("$.riepilogoIva.registrazioneId").value(88))
                .andExpect(jsonPath("$.riepilogoIva.stato").value("VALIDATA"))
                .andExpect(jsonPath("$.riepilogoIva.imponibile").value(100.0))
                .andExpect(jsonPath("$.riepilogoIva.imposta").value(22.0));
        }
        verify(coda, times(2)).confermaBozzaFattura(7L, 3L);
        verify(iva, times(2)).conferma(eq(41L), any());
    }


    @Test
    void retryIvaGiaValidataRestituisceLaRegistrazioneEsistenteSenzaCrearneUnAltra() {
        DocumentoAmministrativoRepository documenti = mock(DocumentoAmministrativoRepository.class);
        RevisioneIvaService revisione = mock(RevisioneIvaService.class);
        RegistrazioneIvaService registrazioni = mock(RegistrazioneIvaService.class);
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(41L);
        RegistrazioneIvaResponse validata = new RegistrazioneIvaResponse(
            88L, 41L, "SINT-2026-001", LocalDate.of(2026, 12, 28),
            RegistrazioneIva.Direzione.ACQUISTO, LocalDate.of(2026, 12, 28),
            "ACQUISTI", 2026, 12L, "TD01", "EUR", StatoRegistrazioneIva.VALIDATA,
            null, List.of(), Instant.parse("2026-12-28T10:00:00Z"), Instant.parse("2026-12-28T10:00:00Z"));
        when(documenti.findByIdForUpdate(41L)).thenReturn(Optional.of(documento));
        when(registrazioni.trovaPerDocumento(41L)).thenReturn(Optional.of(validata));
        ConfermaIvaSingolaService service = new ConfermaIvaSingolaService(documenti, revisione, registrazioni);

        Map<String, Object> esito = service.conferma(41L,
            new RevisioneIvaDocumentoRequest("ACQUISTO", "retry sintetico", List.of()));

        assertEquals("IVA_CONFERMATA", esito.get("stato"));
        assertSame(validata, esito.get("registrazione"));
        assertEquals(true, esito.get("idempotente"));
        verifyNoInteractions(revisione);
        verify(registrazioni, never()).creaBozzaDaDocumento(anyLong());
        verify(registrazioni, never()).valida(anyLong(), anyString());
    }


    @Test
    void retryDocumentoGiaCreatoRiutilizzaIlDocumentoSenzaRichiamareAutomazione() throws Exception {
        ImportazioneDocumentoService parser = mock(ImportazioneDocumentoService.class);
        ImportazioneZipService zip = mock(ImportazioneZipService.class);
        ImportazioneAutomaticaService automazione = mock(ImportazioneAutomaticaService.class);
        ImportazioneDocumentaleRepository importazioni = mock(ImportazioneDocumentaleRepository.class);
        DocumentoAmministrativoRepository documenti = mock(DocumentoAmministrativoRepository.class);
        StorageDocumentiService storage = mock(StorageDocumentiService.class);
        CodaImportazioniService service = new CodaImportazioniService(
            parser, zip, automazione, importazioni, documenti, storage, new ObjectMapper());

        ImportazioneDocumentale elemento = new ImportazioneDocumentale();
        elemento.setId(7L);
        elemento.setStato(ImportazioneDocumentale.Stato.REGISTRATA);
        elemento.setDocumentoId(41L);
        DocumentoAmministrativo documentoEsistente = new DocumentoAmministrativo();
        documentoEsistente.setId(41L);
        when(importazioni.findByIdForUpdate(7L)).thenReturn(Optional.of(elemento));
        when(documenti.findFirstByDatiEstrattiContaining("\"importazioneCodaId\":7,"))
            .thenReturn(Optional.of(documentoEsistente));

        DocumentoAmministrativo primoRetry = service.confermaBozzaFattura(7L, 3L);
        DocumentoAmministrativo secondoRetry = service.confermaBozzaFattura(7L, 3L);

        assertSame(documentoEsistente, primoRetry);
        assertSame(documentoEsistente, secondoRetry);
        assertEquals(41L, elemento.getDocumentoId());
        assertEquals(ImportazioneDocumentale.Stato.REGISTRATA, elemento.getStato());
        verify(documenti, times(2)).findFirstByDatiEstrattiContaining(anyString());
        verifyNoInteractions(automazione);
    }

    @Test
    void percorsoSoloDocumentoNonInvocaLaConfermaIva() throws Exception {
        CodaImportazioniService coda = mock(CodaImportazioniService.class);
        ConfermaIvaSingolaService iva = mock(ConfermaIvaSingolaService.class);
        DocumentoAmministrativo documento = mock(DocumentoAmministrativo.class);
        when(coda.confermaBozzaFattura(7L, 2L)).thenReturn(documento);

        controller(coda, iva).confermaBozzaFattura(7L, new ImportazioneConfermaBozzaRequest(2L));

        verify(coda).confermaBozzaFattura(7L, 2L);
        verifyNoInteractions(iva);
    }
}
