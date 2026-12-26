package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.simulazione.MargineGlobaleSimulator;
import com.example.gestionale_auto.iva.dto.RevisioneIvaDocumentoRequest;
import com.example.gestionale_auto.iva.dto.RevisioneIvaDocumentoRequest.RigaRevisioneIvaRequest;
import com.example.gestionale_auto.iva.model.StatoLiquidazioneMargineGlobale;
import com.example.gestionale_auto.iva.model.StatoLiquidazionePeriodicaIva;
import com.example.gestionale_auto.iva.repository.LiquidazioneMargineGlobaleRepository;
import com.example.gestionale_auto.iva.repository.LiquidazionePeriodicaIvaRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RevisioneIvaServiceTest {

    private RevisioneIvaService service(DocumentoAmministrativoRepository documents,
            LiquidazionePeriodicaIvaRepository vatPeriods, LiquidazioneMargineGlobaleRepository marginPeriods) {
        return new RevisioneIvaService(documents, vatPeriods, marginPeriods,
            new ObjectMapper(), mock(MargineGlobaleSimulator.class));
    }

    private DocumentoAmministrativo document() {
        DocumentoAmministrativo d = new DocumentoAmministrativo();
        d.setId(41L);
        d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        d.setDataDocumento(LocalDate.of(2026, 10, 15));
        d.setNumeroDocumento("FT-41");
        d.setDatiEstratti("""
            {"campiDocumento":{"direzioneSuggerita":"VENDITA"},
             "riepiloghiIva":[{"aliquotaIva":"22.00","natura":null,"imponibile":"100.00",
             "imposta":"22.00","esigibilitaIva":"I","riferimentoNormativo":null,
             "speseAccessorie":"0.00","arrotondamento":"0.00"}]}
            """);
        return d;
    }

    @Test
    void dettaglioConservaValoriXmlECalcoloAtteso() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        when(documents.findById(41L)).thenReturn(Optional.of(document()));
        RevisioneIvaService service = service(documents,
            mock(LiquidazionePeriodicaIvaRepository.class), mock(LiquidazioneMargineGlobaleRepository.class));

        var result = service.dettaglio(41L);

        assertEquals(22.00, ((Number) result.get("totaleImpostaAttesa")).doubleValue(), 0.001);
        var row = (java.util.Map<?, ?>) ((java.util.List<?>) result.get("righe")).get(0);
        assertEquals(22.00, ((Number) row.get("impostaXml")).doubleValue(), 0.001);
        assertEquals(0.00, ((Number) row.get("differenzaImposta")).doubleValue(), 0.001);
        assertEquals("ORDINARIO_DA_CONFERMARE", row.get("classificazioneSuggerita"));
    }

    @Test
    void confermaSalvaSoloRevisioneStagingEAuditNelloSnapshot() throws Exception {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        when(vatPeriods.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
            eq(StatoLiquidazionePeriodicaIva.CONFERMATA), any(), any())).thenReturn(false);
        when(marginPeriods.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
            eq(StatoLiquidazioneMargineGlobale.CONFERMATA), any(), any())).thenReturn(false);
        when(documents.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        RevisioneIvaService service = service(documents, vatPeriods, marginPeriods);
        var request = new RevisioneIvaDocumentoRequest("VENDITA", null, java.util.List.of(
            new RigaRevisioneIvaRequest(1, "ORDINARIO", new BigDecimal("100.00"),
                new BigDecimal("22.00"), null, null, "VENDITA_ORDINARIA",
                false, null, null, null, null)));

        service.conferma(41L, request);

        JsonNode saved = new ObjectMapper().readTree(d.getDatiEstratti());
        assertEquals("CONFERMATA_STAGING", saved.path("revisioneIva").path("stato").asText());
        assertEquals(1, saved.path("auditRevisioneIva").size());
        assertTrue(saved.path("revisioneIva").path("righe").get(0).has("xmlOriginale"));
        verify(documents, times(1)).save(d);
        verifyNoInteractions(mock(MargineGlobaleSimulator.class));
    }

    @Test
    void acquistoOrdinarioSenzaDetraibilitaVieneBloccato() {
        DocumentoAmministrativoRepository documents = mock(DocumentoAmministrativoRepository.class);
        LiquidazionePeriodicaIvaRepository vatPeriods = mock(LiquidazionePeriodicaIvaRepository.class);
        LiquidazioneMargineGlobaleRepository marginPeriods = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo d = document();
        d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        when(documents.findByIdForUpdate(41L)).thenReturn(Optional.of(d));
        when(vatPeriods.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
            eq(StatoLiquidazionePeriodicaIva.CONFERMATA), any(), any())).thenReturn(false);
        when(marginPeriods.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
            eq(StatoLiquidazioneMargineGlobale.CONFERMATA), any(), any())).thenReturn(false);

        RevisioneIvaService service = service(documents, vatPeriods, marginPeriods);
        var request = new RevisioneIvaDocumentoRequest("ACQUISTO", null, java.util.List.of(
            new RigaRevisioneIvaRequest(1, "ORDINARIO", new BigDecimal("100.00"),
                new BigDecimal("22.00"), null, null, "SPESA_DETRAIBILE",
                false, null, null, null, null)));

        assertThrows(ResponseStatusException.class, () -> service.conferma(41L, request));
        verify(documents, never()).save(any());
    }
}
