package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ImportazioneConfermaRequest;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.dto.PrimaNotaResponse;
import com.example.gestionale_auto.contabilita.dto.PropostaContabileAutomaticaResponse;
import com.example.gestionale_auto.contabilita.model.OriginePrimaNota;
import com.example.gestionale_auto.contabilita.model.PrimaNota;
import com.example.gestionale_auto.contabilita.model.StatoPrimaNota;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.contabilita.service.ContabilitaService;
import com.example.gestionale_auto.contabilita.service.PropostaContabileService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DataJpaTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:importazione-transazioni;MODE=MySQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS gestionale_auto",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ImportazioneTransazioniService.class, ImportazioneAutomaticaService.class, ImportazioneTransazioniIntegrationTest.TestConfig.class})
class ImportazioneTransazioniIntegrationTest {
    @Autowired private ImportazioneAutomaticaService automazione;
    @Autowired private DocumentoAmministrativoRepository documenti;
    @Autowired private PrimaNotaRepository primeNote;
    @Autowired private EntityManager entityManager;

    @MockBean private ImportazioneDocumentoService importazione;
    @MockBean private PropostaContabileService proposte;
    @MockBean private ContabilitaService contabilita;

    @Test
    void ilDocumentoRestaAcquisitoQuandoLaTransazioneDiGenerazionePropostaVaInRollback() {
        when(importazione.conferma(any(ImportazioneConfermaRequest.class))).thenAnswer(invocation ->
            documenti.saveAndFlush(documento()));
        when(proposte.generaBozzaAutomatica(anyLong())).thenAnswer(invocation -> {
            Long documentoId = invocation.getArgument(0);
            DocumentoAmministrativo documento = documenti.findById(documentoId).orElseThrow();
            primeNote.saveAndFlush(bozza(documento, "DOCUMENTO:" + documentoId + ":CAUSALE:7"));
            throw new ResponseStatusException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY,
                "Causale non configurata");
        });

        DocumentoAmministrativo acquisito = automazione.conferma(new ImportazioneConfermaRequest(null, null));
        entityManager.flush();
        entityManager.clear();

        DocumentoAmministrativo persistito = documenti.findById(acquisito.getId()).orElseThrow();
        assertEquals("DA_VERIFICARE", statoAutomazione(persistito));
        assertTrue(persistito.getDatiEstratti().contains("Causale non configurata"));
        assertTrue(primeNote.findByChiaveIdempotenza("DOCUMENTO:" + acquisito.getId() + ":CAUSALE:7").isEmpty(),
            "La scrittura parziale della fase proposta deve essere rollbackata.");
    }

    @Test
    void unNuovoTentativoRiutilizzaLaBozzaENonCreaUnaSecondaPrimaNota() {
        when(importazione.conferma(any(ImportazioneConfermaRequest.class))).thenAnswer(invocation ->
            documenti.saveAndFlush(documento()));
        AtomicInteger tentativiContabilizzazione = new AtomicInteger();
        when(proposte.generaBozzaAutomatica(anyLong())).thenAnswer(invocation -> {
            Long documentoId = invocation.getArgument(0);
            String chiave = "DOCUMENTO:" + documentoId + ":CAUSALE:7";
            PrimaNota esistente = primeNote.findByChiaveIdempotenza(chiave).orElseGet(() -> {
                DocumentoAmministrativo documento = documenti.findById(documentoId).orElseThrow();
                return primeNote.saveAndFlush(bozza(documento, chiave));
            });
            return new PropostaContabileAutomaticaResponse(7L, "ACQ-SPECIFICA", 1,
                new BigDecimal("100.00"), "Causale specifica", risposta(esistente.getId()), true);
        });
        when(contabilita.contabilizza(anyLong())).thenAnswer(invocation -> {
            Long primaNotaId = invocation.getArgument(0);
            PrimaNota nota = primeNote.findById(primaNotaId).orElseThrow();
            nota.setStato(StatoPrimaNota.CONTABILIZZATA);
            primeNote.saveAndFlush(nota);
            if (tentativiContabilizzazione.getAndIncrement() == 0) {
                throw new ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                    "Periodo contabile chiuso");
            }
            return risposta(primaNotaId);
        });

        DocumentoAmministrativo primoEsito = automazione.conferma(new ImportazioneConfermaRequest(null, null));
        Long documentoId = primoEsito.getId();
        Long primaNotaId = leggiPrimaNotaId(primoEsito);
        assertEquals("DA_VERIFICARE", statoAutomazione(primoEsito));
        PrimaNota bozzaConservata = primeNote.findByChiaveIdempotenza("DOCUMENTO:" + documentoId + ":CAUSALE:7")
            .orElseThrow();
        assertEquals(primaNotaId, bozzaConservata.getId());
        assertEquals(StatoPrimaNota.BOZZA, bozzaConservata.getStato(),
            "La modifica parziale della contabilizzazione deve essere rollbackata.");

        DocumentoAmministrativo secondoEsito = automazione.riprova(documentoId);
        entityManager.flush();
        entityManager.clear();

        assertEquals("CONTABILIZZATA", statoAutomazione(secondoEsito));
        assertEquals(primaNotaId, leggiPrimaNotaId(secondoEsito));
        PrimaNota contabilizzata = primeNote.findByChiaveIdempotenza("DOCUMENTO:" + documentoId + ":CAUSALE:7")
            .orElseThrow();
        assertEquals(primaNotaId, contabilizzata.getId(),
            "Il retry deve riutilizzare la bozza identificata dalla chiave idempotente.");
        assertEquals(StatoPrimaNota.CONTABILIZZATA, contabilizzata.getStato(),
            "La contabilizzazione riuscita deve essere committata nella propria transazione.");
        assertEquals(2, tentativiContabilizzazione.get());
    }

    @Test
    void ilVincoloUnivocoImpedisceDueBozzeConLaStessaChiaveIdempotente() {
        DocumentoAmministrativo documento = documenti.saveAndFlush(documento());
        String chiave = "DOCUMENTO:" + documento.getId() + ":CAUSALE:7";
        primeNote.saveAndFlush(bozza(documento, chiave));

        PrimaNota duplicata = bozza(documento, chiave);
        assertThrows(DataIntegrityViolationException.class, () -> primeNote.saveAndFlush(duplicata));
    }

    private DocumentoAmministrativo documento() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        documento.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
        documento.setDataDocumento(LocalDate.of(2026, 12, 1));
        documento.setValuta("EUR");
        documento.setNumeroDocumento("TEST-TRANS-001");
        documento.setDatiEstratti("{\"campiDocumento\":{\"numero\":\"TEST-TRANS-001\"}}");
        return documento;
    }

    private PrimaNota bozza(DocumentoAmministrativo documento, String chiave) {
        PrimaNota nota = new PrimaNota();
        nota.setDataRegistrazione(documento.getDataDocumento());
        nota.setDescrizione("Bozza test transazionale");
        nota.setDocumento(documento);
        nota.setOrigine(OriginePrimaNota.DOCUMENTO);
        nota.setChiaveIdempotenza(chiave);
        nota.setStato(StatoPrimaNota.BOZZA);
        nota.setUtenteCreazione("test");
        return nota;
    }

    private PrimaNotaResponse risposta(Long id) {
        return new PrimaNotaResponse(id, LocalDate.of(2026, 12, 1), "Bozza test", null, "TEST-TRANS-001",
            null, null, null, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            null, null, null, null, null, null, null, null, null, List.of());
    }

    private String statoAutomazione(DocumentoAmministrativo documento) {
        try {
            return new ObjectMapper().readTree(documento.getDatiEstratti())
                .path("automazioneContabile").path("stato").asText();
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private Long leggiPrimaNotaId(DocumentoAmministrativo documento) {
        try {
            return new ObjectMapper().readTree(documento.getDatiEstratti())
                .path("automazioneContabile").path("primaNotaId").asLong();
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    @TestConfiguration
    static class TestConfig {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
    }
}
