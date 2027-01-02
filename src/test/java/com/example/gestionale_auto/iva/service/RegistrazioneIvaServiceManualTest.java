package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.iva.dto.CreaRegistrazioneIvaManualeRequest;
import com.example.gestionale_auto.iva.dto.RigaRegistrazioneIvaRequest;
import com.example.gestionale_auto.iva.model.RegistrazioneIva;
import com.example.gestionale_auto.iva.model.StatoRegistrazioneIva;
import com.example.gestionale_auto.iva.model.TrattamentoRigaIva;
import com.example.gestionale_auto.iva.model.StatoLiquidazionePeriodicaIva;
import com.example.gestionale_auto.iva.repository.EventoRegistrazioneIvaRepository;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import com.example.gestionale_auto.iva.repository.LiquidazionePeriodicaIvaRepository;
import com.example.gestionale_auto.iva.repository.OperazioneMargineIvaRepository;
import com.example.gestionale_auto.iva.repository.MovimentoF24Repository;
import com.example.gestionale_auto.iva.repository.LiquidazioneMargineGlobaleRepository;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RegistrazioneIvaServiceManualTest {
    @Test
    void creaNotaCreditoManualeConSegniNegativiEAudit() {
        var documents = mock(DocumentoAmministrativoRepository.class);
        var registrations = mock(RegistrazioneIvaRepository.class);
        var events = mock(EventoRegistrazioneIvaRepository.class);
        var periods = mock(LiquidazionePeriodicaIvaRepository.class);
        var margin = mock(OperazioneMargineIvaRepository.class);
        var f24 = mock(MovimentoF24Repository.class);
        var journal = mock(PrimaNotaRepository.class);
        var marginLiquidations = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo doc = new DocumentoAmministrativo();
        doc.setId(54L);
        doc.setTipo(DocumentoAmministrativo.Tipo.NOTA_CREDITO);
        doc.setDataDocumento(LocalDate.of(2026, 12, 1));
        doc.setValuta("EUR");
        doc.setImponibile(new BigDecimal("-100.00"));
        doc.setImposta(new BigDecimal("-22.00"));
        doc.setTotale(new BigDecimal("-122.00"));
        when(documents.findById(54L)).thenReturn(Optional.of(doc));
        when(registrations.findByDocumentoId(54L)).thenReturn(Optional.empty());
        when(periods.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
            eq(StatoLiquidazionePeriodicaIva.CONFERMATA), any(), any())).thenReturn(false);
        when(registrations.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var service = new RegistrazioneIvaService(documents, registrations, new ObjectMapper(), events, periods, margin, f24, journal, marginLiquidations);
        var request = new CreaRegistrazioneIvaManualeRequest(LocalDate.of(2026, 12, 1),
            RegistrazioneIva.Direzione.ACQUISTO, "TD04", List.of(
                new RigaRegistrazioneIvaRequest(null, 1, new BigDecimal("22.00"), null,
                    new BigDecimal("-100.00"), new BigDecimal("-22.00"), "I", null,
                    TrattamentoRigaIva.DA_VERIFICARE, BigDecimal.ZERO)), "Nota credito manuale verificata");

        var result = service.creaBozzaManuale(54L, request);

        assertEquals(RegistrazioneIva.Direzione.ACQUISTO, result.direzione());
        assertEquals(1, result.righe().size());
        assertEquals(new BigDecimal("-100.00"), result.righe().get(0).imponibile());
        assertEquals(new BigDecimal("-22.00"), result.righe().get(0).imposta());
        verify(registrations).save(any());
        verify(documents).save(doc);
        verify(events).save(any());
        try {
            var snapshot = new ObjectMapper().readTree(doc.getDatiEstratti());
            assertEquals(1, snapshot.path("riepiloghiIvaManuali").size());
            assertEquals("INSERIMENTO_MANUALE", snapshot.path("origineRiepiloghiIva").asText());
            assertEquals("INSERIMENTO_MANUALE", snapshot.path("campiDocumento").path("quadraturaIva").path("statoRianalisi").asText());
            assertTrue(snapshot.path("campiDocumento").path("quadraturaIva").path("coerente").asBoolean());
        } catch (Exception e) { fail(e); }
    }

    @Test
    void bloccaValidazioneRegistrazioneManualePrimaApprovazioneAnteprimaAggregata() {
        var documents = mock(DocumentoAmministrativoRepository.class);
        var registrations = mock(RegistrazioneIvaRepository.class);
        var events = mock(EventoRegistrazioneIvaRepository.class);
        var periods = mock(LiquidazionePeriodicaIvaRepository.class);
        var margin = mock(OperazioneMargineIvaRepository.class);
        var f24 = mock(MovimentoF24Repository.class);
        var journal = mock(PrimaNotaRepository.class);
        var marginLiquidations = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo doc = new DocumentoAmministrativo();
        doc.setDatiEstratti("""
            {"origineRiepiloghiIva":"INSERIMENTO_MANUALE",
             "riepiloghiIvaManuali":[{"numeroRiga":1,"aliquotaIva":"22","imponibile":"100","imposta":"22"}]}
            """);
        RegistrazioneIva registration = new RegistrazioneIva();
        registration.setId(99L);
        registration.setDocumento(doc);
        registration.setDataRegistrazione(LocalDate.of(2026, 12, 1));
        registration.setDirezione(RegistrazioneIva.Direzione.ACQUISTO);
        registration.setStato(StatoRegistrazioneIva.DA_VERIFICARE);
        when(registrations.findById(99L)).thenReturn(Optional.of(registration));

        var service = new RegistrazioneIvaService(documents, registrations, new ObjectMapper(), events, periods, margin, f24, journal, marginLiquidations);

        assertThrows(ResponseStatusException.class, () -> service.valida(99L, "Test"));
        verify(registrations, never()).save(any());
    }

    @Test
    void rifiutaNotaCreditoManualeConImportiPositivi() {
        var documents = mock(DocumentoAmministrativoRepository.class);
        var registrations = mock(RegistrazioneIvaRepository.class);
        var events = mock(EventoRegistrazioneIvaRepository.class);
        var periods = mock(LiquidazionePeriodicaIvaRepository.class);
        var margin = mock(OperazioneMargineIvaRepository.class);
        var f24 = mock(MovimentoF24Repository.class);
        var journal = mock(PrimaNotaRepository.class);
        var marginLiquidations = mock(LiquidazioneMargineGlobaleRepository.class);
        DocumentoAmministrativo doc = new DocumentoAmministrativo();
        doc.setId(54L);
        doc.setTipo(DocumentoAmministrativo.Tipo.NOTA_CREDITO);
        doc.setDataDocumento(LocalDate.of(2026, 12, 1));
        when(documents.findById(54L)).thenReturn(Optional.of(doc));
        when(registrations.findByDocumentoId(54L)).thenReturn(Optional.empty());
        when(periods.existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
            eq(StatoLiquidazionePeriodicaIva.CONFERMATA), any(), any())).thenReturn(false);

        var service = new RegistrazioneIvaService(documents, registrations, new ObjectMapper(), events, periods, margin, f24, journal, marginLiquidations);
        var request = new CreaRegistrazioneIvaManualeRequest(LocalDate.of(2026, 12, 1),
            RegistrazioneIva.Direzione.ACQUISTO, "TD04", List.of(
                new RigaRegistrazioneIvaRequest(null, 1, new BigDecimal("22.00"), null,
                    new BigDecimal("100.00"), new BigDecimal("22.00"), "I", null,
                    TrattamentoRigaIva.DA_VERIFICARE, BigDecimal.ZERO)), "Segno errato");

        assertThrows(ResponseStatusException.class, () -> service.creaBozzaManuale(54L, request));
        verify(registrations, never()).save(any());
        verify(events, never()).save(any());
    }
}
