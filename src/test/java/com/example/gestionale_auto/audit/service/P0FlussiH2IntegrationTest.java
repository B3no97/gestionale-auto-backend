package com.example.gestionale_auto.audit.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.repository.*;
import com.example.gestionale_auto.contabilita.model.PeriodoContabile;
import com.example.gestionale_auto.contabilita.model.StatoPeriodoContabile;
import com.example.gestionale_auto.contabilita.service.PeriodiContabiliService;
import com.example.gestionale_auto.contabilita.repository.*;
import com.example.gestionale_auto.iva.repository.*;
import com.example.gestionale_auto.repository.AutoRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:p0-flussi;MODE=MySQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS gestionale_auto",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({AuditAnomalieService.class, PeriodiContabiliService.class, P0FlussiH2IntegrationTest.JsonConfig.class})
class P0FlussiH2IntegrationTest {
    @TestConfiguration static class JsonConfig {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
    }

    @Autowired private AuditAnomalieService audit;
    @Autowired private PeriodiContabiliService periodiService;
    @Autowired private DocumentoAmministrativoRepository documenti;
    @Autowired private ImportazioneDocumentaleRepository importazioni;
    @Autowired private PeriodoContabileRepository periodi;
    @Autowired private RegistrazioneIvaRepository iva;
    @Autowired private PrimaNotaRepository primaNota;
    @Autowired private OperazioneMargineIvaRepository margine;
    @Autowired private AnagraficaAmministrativaRepository anagrafiche;

    @BeforeEach void pulizia() {
        primaNota.deleteAll(); margine.deleteAll(); iva.deleteAll();
        importazioni.deleteAll(); documenti.deleteAll(); anagrafiche.deleteAll(); periodi.deleteAll();
    }

    @Test
    void auditRealeH2RilevaVenditaSenzaClienteECatenaDocumentaleInterrotta() {
        DocumentoAmministrativo vendita = new DocumentoAmministrativo();
        vendita.setTipo(DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        vendita.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
        vendita.setNumeroDocumento("SYNTH-SELL-001");
        vendita.setDataDocumento(LocalDate.of(2026, 7, 15));
        vendita.setTotale(new java.math.BigDecimal("122.00"));
        documenti.saveAndFlush(vendita);

        var result = audit.analizza(LocalDate.of(2026, 7, 1), LocalDate.of(2026, 9, 30));
        @SuppressWarnings("unchecked") List<java.util.Map<String,Object>> anomalie =
            (List<java.util.Map<String,Object>>) result.get("anomalie");
        assertTrue(anomalie.stream().anyMatch(a -> "VENDITE_SENZA_CONTROPARTE".equals(a.get("codice"))
            && ((Number)a.get("conteggio")).longValue() == 1));
        assertTrue(anomalie.stream().anyMatch(a -> "DOCUMENTI_SENZA_REGISTRAZIONE_IVA".equals(a.get("codice"))
            && ((Number)a.get("conteggio")).longValue() == 1));
        assertTrue(anomalie.stream().anyMatch(a -> "DOCUMENTI_SENZA_PRIMA_NOTA".equals(a.get("codice"))
            && ((Number)a.get("conteggio")).longValue() == 1));
    }

    @Test
    void repositoryCodaOperativaNonRestituisceRegistrateOArchiviate() {
        for (ImportazioneDocumentale.Stato stato : ImportazioneDocumentale.Stato.values()) {
            ImportazioneDocumentale item = new ImportazioneDocumentale();
            item.setNomeOriginale("synthetic-" + stato + ".xml");
            item.setTipoContenuto("application/xml");
            item.setDimensioneBytes(1);
            item.setStato(stato);
            importazioni.save(item);
        }
        List<ImportazioneDocumentale> queue = importazioni.findTop100ByStatoInOrderByCreatoIlDesc(List.of(
            ImportazioneDocumentale.Stato.DA_REVISIONARE, ImportazioneDocumentale.Stato.ERRORE));
        assertEquals(2, queue.size());
        assertTrue(queue.stream().allMatch(i -> i.getStato() == ImportazioneDocumentale.Stato.DA_REVISIONARE
            || i.getStato() == ImportazioneDocumentale.Stato.ERRORE));
    }

    @Test
    void chiusuraPeriodoVuotoRestaBloccataSuDatabaseH2() {
        PeriodoContabile p = new PeriodoContabile();
        p.setAnno(2026); p.setDataInizio(LocalDate.of(2026,1,1)); p.setDataFine(LocalDate.of(2026,12,31));
        p.setStato(StatoPeriodoContabile.APERTO);
        p = periodi.saveAndFlush(p);
        Long id = p.getId();
        assertThrows(ResponseStatusException.class, () -> periodiService.chiudi(id, "Test sintetico periodo vuoto"));
        assertEquals(StatoPeriodoContabile.APERTO, periodi.findById(id).orElseThrow().getStato());
    }
}
