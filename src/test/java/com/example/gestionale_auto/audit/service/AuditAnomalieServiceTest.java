package com.example.gestionale_auto.audit.service;

import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.*;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.iva.repository.*;
import com.example.gestionale_auto.iva.model.RegistrazioneIva;
import com.example.gestionale_auto.iva.model.StatoRegistrazioneIva;
import java.time.Instant;
import com.example.gestionale_auto.repository.AutoRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuditAnomalieServiceTest {
    @Test
    void segnalaVenditaSenzaControparteECatenaDocumentoIvaContabilitaIncompleta() {
        var documents = mock(DocumentoAmministrativoRepository.class);
        var imports = mock(ImportazioneDocumentaleRepository.class);
        var vat = mock(RegistrazioneIvaRepository.class);
        var entries = mock(PrimaNotaRepository.class);
        var margin = mock(OperazioneMargineIvaRepository.class);
        var parties = mock(AnagraficaAmministrativaRepository.class);
        var cars = mock(AutoRepository.class);
        var invoice = new DocumentoAmministrativo();
        invoice.setId(77L); invoice.setTipo(DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        invoice.setDataDocumento(LocalDate.of(2026, 7, 10));
        when(documents.findAllByDataDocumentoBetweenAndStatoNotOrderByDataDocumentoAscIdAsc(
            any(), any(), eq(DocumentoAmministrativo.Stato.ARCHIVIATO))).thenReturn(List.of(invoice));
        var legacyRegistration = new RegistrazioneIva();
        legacyRegistration.setDataRegistrazione(LocalDate.of(2026, 7, 10));
        legacyRegistration.setCreatoIl(Instant.parse("2026-07-10T10:00:00Z"));
        legacyRegistration.setModificatoIl(Instant.parse("2026-07-10T10:00:00Z"));
        legacyRegistration.setStato(StatoRegistrazioneIva.VALIDATA);
        var draftRegistration = new RegistrazioneIva();
        draftRegistration.setDataRegistrazione(LocalDate.of(2026, 7, 11));
        draftRegistration.setCreatoIl(Instant.parse("2026-07-11T10:00:00Z"));
        draftRegistration.setModificatoIl(Instant.parse("2026-07-11T10:00:00Z"));
        draftRegistration.setStato(StatoRegistrazioneIva.DA_VERIFICARE);
        when(vat.findAllByDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(any(), any()))
            .thenReturn(List.of(legacyRegistration, draftRegistration));
        when(vat.findAllByDocumentoIdIn(anyCollection())).thenReturn(List.of());
        when(entries.findAllByOrderByDataRegistrazioneDescIdDesc()).thenReturn(List.of());
        when(entries.findAllByDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(any(), any())).thenReturn(List.of());
        when(entries.findAllByDocumentoIdIn(anyCollection())).thenReturn(List.of());
        when(margin.findAllByDataOperazioneBetweenOrderByDataOperazioneAscIdAsc(any(), any())).thenReturn(List.of());
        when(margin.findAllByDocumentoIdIn(anyCollection())).thenReturn(List.of());
        when(cars.findAll()).thenReturn(List.of());
        when(parties.findAllByOrderByDenominazioneAsc()).thenReturn(List.of());
        when(imports.countByStato(any())).thenReturn(0L);
        var service = new AuditAnomalieService(documents, imports, vat, entries, margin, parties, cars, new ObjectMapper());

        var result = service.analizza(LocalDate.of(2026, 7, 1), LocalDate.of(2026, 9, 30));
        @SuppressWarnings("unchecked") List<java.util.Map<String,Object>> anomalies =
            (List<java.util.Map<String,Object>>) result.get("anomalie");
        assertTrue(anomalies.stream().anyMatch(a -> "VENDITE_SENZA_CONTROPARTE".equals(a.get("codice"))
            && ((Number)a.get("conteggio")).longValue() == 1));
        assertTrue(anomalies.stream().anyMatch(a -> "DOCUMENTI_SENZA_REGISTRAZIONE_IVA".equals(a.get("codice"))));
        assertEquals(true, result.get("solaLettura"));
        assertEquals("2026-12-27.15", result.get("versioneEndpoint"));
        assertTrue(result.containsKey("backendCommit"));
        assertTrue(result.containsKey("backendBuildVersion"));
        assertTrue(result.containsKey("build"));
        assertEquals("2026-12-27.15", result.get("apiVersionCorrente"));
        assertTrue(anomalies.stream().anyMatch(a -> "PROGRESSIVI_REGISTRI_IVA_IMPLEMENTATI".equals(a.get("codice"))
            && "IMPLEMENTATA".equals(a.get("statoFunzione"))));
        assertTrue(anomalies.stream().anyMatch(a -> "PROTOCOLLI_IVA_STORICI_MANCANTI".equals(a.get("codice"))
            && ((Number) a.get("conteggio")).longValue() == 1));
        assertTrue(anomalies.stream().anyMatch(a -> "PROTOCOLLI_IVA_STORICI_MANCANTI".equals(a.get("codice"))
            && ((Number) a.get("registrazioniIvaNonValidateSenzaProtocollo")).longValue() == 1));
        assertTrue(anomalies.stream().anyMatch(a -> "PROTOCOLLO_DOCUMENTALE_PROGRESSIVO_NON_IMPLEMENTATO".equals(a.get("codice"))
            && "DOCUMENTALE_GENERALE".equals(a.get("ambito"))));
    }
}
