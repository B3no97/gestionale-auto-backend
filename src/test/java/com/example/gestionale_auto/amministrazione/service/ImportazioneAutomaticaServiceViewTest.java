package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ImportazioneAutomaticaServiceViewTest {

    @Test
    void esponeStatoInAttesaQuandoIlDocumentoNonHaAncoraEsito() {
        ImportazioneTransazioniService transazioni = mock(ImportazioneTransazioniService.class);
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(7L);
        when(transazioni.caricaDocumento(7L)).thenReturn(documento);
        var service = new ImportazioneAutomaticaService(transazioni, new ObjectMapper());

        var stato = service.statoAutomazione(7L);

        assertEquals("IN_ATTESA", stato.stato());
        assertFalse(stato.retryConsentito());
        assertNull(stato.primaNotaId());
    }

    @Test
    void esponeMotivazioneRiferimentoPrimaNotaERetryPerDaVerificare() {
        ImportazioneTransazioniService transazioni = mock(ImportazioneTransazioniService.class);
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(7L);
        documento.setDatiEstratti("""
            {"automazioneContabile":{"stato":"DA_VERIFICARE","motivazione":"Conto non valido",
             "primaNotaId":81,"causaleId":12,"codiceCausale":"ACQ01","autocontabilizzazioneRichiesta":true}}
            """);
        when(transazioni.caricaDocumento(7L)).thenReturn(documento);
        var service = new ImportazioneAutomaticaService(transazioni, new ObjectMapper());

        var stato = service.statoAutomazione(7L);

        assertEquals("DA_VERIFICARE", stato.stato());
        assertEquals("Conto non valido", stato.motivazione());
        assertEquals(81L, stato.primaNotaId());
        assertEquals(12L, stato.causaleId());
        assertEquals("ACQ01", stato.codiceCausale());
        assertTrue(stato.retryConsentito());
        assertFalse(stato.autocontabilizzata());
    }

    @Test
    void contabilizzatoNonConsenteRetry() {
        ImportazioneTransazioniService transazioni = mock(ImportazioneTransazioniService.class);
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(7L);
        documento.setDatiEstratti("""
            {"automazioneContabile":{"stato":"CONTABILIZZATA","primaNotaId":81,
             "autocontabilizzazioneRichiesta":true,"autocontabilizzata":true}}
            """);
        when(transazioni.caricaDocumento(7L)).thenReturn(documento);
        var service = new ImportazioneAutomaticaService(transazioni, new ObjectMapper());

        var stato = service.statoAutomazione(7L);

        assertEquals("CONTABILIZZATA", stato.stato());
        assertEquals(81L, stato.primaNotaId());
        assertTrue(stato.autocontabilizzata());
        assertFalse(stato.retryConsentito());
    }
}
