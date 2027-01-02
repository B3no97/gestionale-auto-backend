package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.DocumentoRequest;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneConfermaRequest;
import com.example.gestionale_auto.amministrazione.dto.ImportazionePreview;
import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.model.ImportazioneZipBatch;
import com.example.gestionale_auto.amministrazione.model.ImportazioneZipBatchVoce;
import com.example.gestionale_auto.amministrazione.model.ImportazioneZipOrphanScan;
import com.example.gestionale_auto.amministrazione.repository.ImportazioneDocumentaleRepository;
import com.example.gestionale_auto.amministrazione.repository.AllegatoAmministrativoRepository;
import com.example.gestionale_auto.amministrazione.repository.AnagraficaAmministrativaRepository;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.model.*;
import com.example.gestionale_auto.contabilita.repository.*;
import com.example.gestionale_auto.contabilita.service.ContabilitaService;
import com.example.gestionale_auto.contabilita.service.PropostaContabileService;
import com.example.gestionale_auto.contabilita.simulazione.MargineGlobaleSimulator;
import com.example.gestionale_auto.iva.dto.RevisioneIvaDocumentoRequest;
import com.example.gestionale_auto.iva.service.RevisioneIvaService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.example.gestionale_auto.amministrazione.controller.AmministrazioneController;
import com.example.gestionale_auto.iva.service.ConfermaIvaSingolaService;
import com.example.gestionale_auto.iva.service.RegistrazioneIvaService;
import com.example.gestionale_auto.iva.service.ProtocolloIvaService;
import com.example.gestionale_auto.iva.service.ApprovazioneAggregataIvaService;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import com.example.gestionale_auto.iva.repository.EventoRegistrazioneIvaRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DataJpaTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:importazione-pipeline-e2e;MODE=MySQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS gestionale_auto",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ImportazioneDocumentoService.class, ImportazioneTransazioniService.class,
    ImportazioneAutomaticaService.class, PropostaContabileService.class,
    ContabilitaService.class, AmministrazioneService.class, RiconoscimentoAnagraficaService.class,
    RevisioneIvaService.class, CodaImportazioniService.class, RegistrazioneIvaService.class, ConfermaIvaSingolaService.class, ImportazionePipelineH2IntegrationTest.Config.class, SvuotaCodaImportazioniService.class, AmministrazioneController.class})
class ImportazionePipelineH2IntegrationTest {
    @Autowired private ImportazioneDocumentoService parser;
    @Autowired private ImportazioneAutomaticaService automazione;
    @Autowired private ObjectMapper mapper;
    @Autowired private DocumentoAmministrativoRepository documenti;
    @Autowired private AnagraficaAmministrativaRepository anagrafiche;
    @Autowired private ContoContabileRepository conti;
    @Autowired private CausaleContabileRepository causali;
    @Autowired private PeriodoContabileRepository periodi;
    @Autowired private PrimaNotaRepository primeNote;
    @Autowired private RevisioneIvaService revisioneIva;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private CodaImportazioniService codaImportazioni;
    @Autowired private ImportazioneDocumentaleRepository importazioni;
    @Autowired private AllegatoAmministrativoRepository allegatiAmministrativi;
    @Autowired private ConfermaIvaSingolaService confermaIvaSingola;
    @Autowired private AmministrazioneController amministrazioneController;
    @Autowired private RegistrazioneIvaRepository registrazioniIva;
    @Autowired private EventoRegistrazioneIvaRepository eventiIva;
    @MockBean private ProtocolloIvaService protocolliIva;
    @MockBean private ApprovazioneAggregataIvaService approvazioneAggregataIva;
    @MockBean private CompilazioneManualeAttiService compilazioneManualeAtti;
    @MockBean private com.example.gestionale_auto.amministrazione.service.ConfermaMassivaImportazioniService confermaMassiva;
    @MockBean private com.example.gestionale_auto.amministrazione.service.ArchiviazioneDocumentiService archiviazioneDocumenti;
    @MockBean private ImportazioneZipBatchService importazioneZipBatch;
    @MockBean private ImportazioneZipOrphanAuditService importazioneZipOrphanAudit;
    @MockBean private ResetAdminAuthorizationService resetAdminAuthorization;
    @Autowired private SvuotaCodaImportazioniService svuotaCoda;
    @Autowired private com.example.gestionale_auto.amministrazione.repository.ImportazioneZipBatchRepository batches;
    @Autowired private com.example.gestionale_auto.amministrazione.repository.ImportazioneZipBatchVoceRepository batchVoci;
    @Autowired private com.example.gestionale_auto.amministrazione.repository.ImportazioneZipOrphanScanRepository orphanScans;
    @MockBean private ImportazioneZipService zipImportazioni;

    @MockBean private StorageDocumentiService storage;
    @MockBean private MargineGlobaleSimulator simulatoreMargine;

    @AfterEach void pulisciSecurityContext() { SecurityContextHolder.clearContext(); }

    @BeforeEach
    void pulisceArchivioH2() {
        batchVoci.deleteAll(); batches.deleteAll(); orphanScans.deleteAll();
        eventiIva.deleteAll();
        registrazioniIva.deleteAll();
        importazioni.deleteAll();
        allegatiAmministrativi.deleteAll();
        primeNote.deleteAll();
        causali.deleteAll();
        periodi.deleteAll();
        documenti.deleteAll();
        conti.deleteAll();
        anagrafiche.deleteAll();
    }


    @Test
    void svuotaCodaH2EliminaSoloRecordTemporaneiESecondaEsecuzioneNoOp() throws Exception {
        when(resetAdminAuthorization.isAdmin(any())).thenReturn(true);
        var auth = new UsernamePasswordAuthenticationToken("vecto-admin", "test", List.of());
        SecurityContextHolder.getContext().setAuthentication(auth);

        ImportazioneDocumentale row = new ImportazioneDocumentale();
        row.setNomeOriginale("temporaneo.xml"); row.setTipoContenuto("application/xml");
        row.setDimensioneBytes(10); row.setPercorsoStorage("r2:amministrazione/00000000-0000-0000-0000-000000000001/temp.xml");
        row.setStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
        importazioni.saveAndFlush(row);

        ImportazioneZipBatch batch = new ImportazioneZipBatch();
        batch.setHashArchivio("a".repeat(64)); batch.setNomeOriginale("demo.zip");
        batch.setDimensioneBytes(10); batch.setPercorsoArchivio("reupload-required:" + "a".repeat(64));
        batch.setStato("COMPLETATO"); batch.setCreatoDa("test");
        batch = batches.saveAndFlush(batch);
        ImportazioneZipBatchVoce voce = new ImportazioneZipBatchVoce();
        voce.setBatch(batch); voce.setPercorsoEntry("fattura.xml"); voce.setNomeOriginale("fattura.xml");
        voce.setStato("COMPLETATA"); voce.setTentativi(1);
        batchVoci.saveAndFlush(voce);

        ImportazioneZipOrphanScan scan = new ImportazioneZipOrphanScan();
        scan.setOperatore("test"); scan.setOggettiScansionati(1); scan.setRiferimentiDb(1);
        scan.setCandidatiOrfani(0); scan.setReportSha256("b".repeat(64)); scan.setReportJson("{}");
        orphanScans.saveAndFlush(scan);

        var preview = svuotaCoda.anteprima();
        assertEquals(1L, preview.conteggi().get("importazioni_documentali_totale"));
        assertEquals(1L, preview.conteggi().get("importazioni_zip_batch"));
        assertEquals(1L, preview.conteggi().get("importazioni_zip_batch_voci"));
        assertEquals(1L, preview.conteggi().get("importazioni_zip_orphan_scan"));

        var result = svuotaCoda.esegui(SvuotaCodaImportazioniService.CONFERMA, preview.previewToken());
        assertEquals("COMPLETATO", result.esito());
        assertEquals(0, importazioni.count()); assertEquals(0, batches.count());
        assertEquals(0, batchVoci.count()); assertEquals(0, orphanScans.count());
        verify(storage).eliminaStrict(row.getPercorsoStorage());

        var secondPreview = svuotaCoda.anteprima();
        var second = svuotaCoda.esegui(SvuotaCodaImportazioniService.CONFERMA, secondPreview.previewToken());
        assertEquals("NO_OP", second.esito());
        assertEquals(0, importazioni.count()); assertEquals(0, batches.count());
    }


    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void pipelineSinteticaImportazioneRevisioneIvaAnteprimaTrimestraleSenzaLiquidazionePersistente() throws Exception {
        Configurazione cfg = configuraContabilita(true);
        creaPeriodoAperto();
        when(simulatoreMargine.simula(any(MargineGlobaleSimulator.Richiesta.class))).thenReturn(
            new MargineGlobaleSimulator.Risultato(false, "ANTEPRIMA_NON_PERSISTENTE", 2026, 4,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                List.of(), List.of(), List.of(), List.of(), "simulazione sintetica"));

        ImportazionePreview preview = parser.analizza(xmlAcquisto());
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> quadratura = (java.util.Map<String, Object>) preview.campiDocumento().get("quadraturaIva");
        assertEquals(Boolean.TRUE, quadratura.get("coerente"));
        DocumentoAmministrativo documento = automazione.conferma(richiesta(preview, cfg.fornitore().getId()));
        assertEquals("CONTABILIZZATA", stato(documento));
        Long primaNotaId = primaNotaId(documento);
        assertNotNull(primaNotaId);
        assertEquals(1, primeNote.count());

        RevisioneIvaDocumentoRequest revisione = new RevisioneIvaDocumentoRequest("ACQUISTO",
            "Classificazione sintetica verificata su documento di test", List.of(
                new RevisioneIvaDocumentoRequest.RigaRevisioneIvaRequest(1, "ORDINARIO",
                    new BigDecimal("100.00"), new BigDecimal("22.00"), new BigDecimal("100.00"),
                    new BigDecimal("22.00"), "SPESA_DETRAIBILE", false, null, null, null, null)));
        var conferma = revisioneIva.conferma(documento.getId(), revisione);
        assertEquals("CONFERMATA_STAGING", conferma.get("statoRevisione"));
        assertEquals(1, primeNote.count()); // La revisione IVA non duplica la scrittura contabile.

        var anteprima = revisioneIva.anteprimaAggregata(LocalDate.of(2026, 10, 1),
            LocalDate.of(2026, 12, 31), BigDecimal.ZERO, BigDecimal.ZERO);
        assertEquals(1, anteprima.get("documentiAnalizzati"));
        assertEquals(1, anteprima.get("documentiConfermati"));
        assertEquals(0, anteprima.get("documentiDaConfermare"));
        assertEquals(Boolean.TRUE, anteprima.get("quadraturaXmlAggregataCoerente"));
        assertEquals(Boolean.TRUE, anteprima.get("anteprimaCompleta"));
        assertEquals(Boolean.TRUE, anteprima.get("soloAnteprima"));
        assertEquals(new BigDecimal("22.00"), anteprima.get("ivaCreditoDetraibile"));
        assertEquals(new BigDecimal("0.00"), anteprima.get("f24Proposto"));
        assertEquals(new BigDecimal("22.00"), anteprima.get("creditoDaRiportareProposto"));
        assertEquals(1, documenti.count());
        assertEquals(1, primeNote.count());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void erroreIvaDopoAcquisizioneAnnullaDocumentoEAnagraficaNellaStessaTransazione() throws Exception {
        ImportazionePreview preview = parser.analizza(xmlAcquisto());
        ImportazioneConfermaRequest request = richiesta(preview, null);
        assertEquals(0, documenti.count());
        assertEquals(0, anagrafiche.count());

        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        assertThrows(ResponseStatusException.class, () -> transaction.execute(status -> {
            parser.conferma(request);
            // Simula un errore della fase IVA successiva alla creazione documento/anagrafica.
            throw new ResponseStatusException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY,
                "IVA sintetica forzata non valida");
        }));

        assertEquals(0, documenti.count(), "Il documento deve essere rollbackato insieme alla conferma IVA.");
        assertEquals(0, anagrafiche.count(), "L'anagrafica creata durante l'acquisizione deve essere rollbackata.");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void erroreIvaUnificatoRollbackaDocumentoAnagraficaEStatoCodaConOriginaleConservato() throws Exception {
        mapper.findAndRegisterModules();
        ImportazionePreview preview = parser.analizza(xmlAcquisto());
        ObjectNode root = mapper.valueToTree(preview);
        ObjectNode draft = root.putObject("bozzaFattura");
        draft.put("versione", 1);
        draft.put("direzione", "ACQUISTO");
        draft.set("documento", mapper.valueToTree(
            documentoDaPreview(preview, DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO)));
        ImportazioneDocumentale elemento = new ImportazioneDocumentale();
        elemento.setNomeOriginale("fattura-sintetica.xml");
        elemento.setTipoContenuto("application/xml");
        elemento.setStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
        elemento.setPercorsoStorage("r2:originale/fattura-sintetica.xml");
        elemento.setSha256("abc123");
        elemento.setAnteprimaJson(mapper.writeValueAsString(root));
        elemento = importazioni.saveAndFlush(elemento);
        Long importazioneId = elemento.getId();
        when(storage.leggi("r2:originale/fattura-sintetica.xml")).thenReturn(xmlAcquisto().getBytes());
        when(storage.salva(any())).thenReturn("r2:allegato/nuovo-documento.xml");

        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        assertThrows(ResponseStatusException.class, () -> transaction.execute(status -> {
            try {
                codaImportazioni.confermaBozzaFatturaUnificata(importazioneId, 1L);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            // Simula il fallimento della validazione IVA dopo le scritture documentali.
            throw new ResponseStatusException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY,
                "IVA sintetica forzata non valida");
        }));

        assertEquals(0, documenti.count());
        assertEquals(0, anagrafiche.count());
        ImportazioneDocumentale ripristinata = importazioni.findById(importazioneId).orElseThrow();
        assertEquals(ImportazioneDocumentale.Stato.DA_REVISIONARE, ripristinata.getStato());
        assertEquals("r2:originale/fattura-sintetica.xml", ripristinata.getPercorsoStorage());
        verify(storage, never()).elimina("r2:originale/fattura-sintetica.xml");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void refreshAnalisiAggiornaVersioneHashEStatoNonStale() throws Exception {
        ImportazionePreview preview = parser.analizza(xmlAcquisto());
        DocumentoAmministrativo documento = parser.conferma(richiesta(preview, null));

        revisioneIva.aggiornaRiferimentoAnalisi(documento.getId());

        DocumentoAmministrativo aggiornato = documenti.findById(documento.getId()).orElseThrow();
        ObjectNode snapshot = (ObjectNode) mapper.readTree(aggiornato.getDatiEstratti());
        assertEquals(4, snapshot.path("rianalisiSnapshotVersione").asInt());
        assertEquals(4, snapshot.path("campiDocumento").path("versioneParserIva").asInt());
        assertEquals(1, snapshot.path("campiDocumento").path("versioneHashRiepiloghiIva").asInt());
        assertTrue(snapshot.path("campiDocumento").path("hashRiepiloghiIva").asText().matches("[0-9a-f]{64}"));
        assertEquals(Boolean.FALSE, revisioneIva.dettaglio(documento.getId()).get("snapshotStale"));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void fatturaAcquistoConfigurataGeneraEContabilizzaScritturaQuadrata() throws Exception {
        Configurazione cfg = configuraContabilita(true);
        creaPeriodoAperto();
        ImportazionePreview preview = parser.analizza(xmlAcquisto());
        ImportazioneConfermaRequest request = richiesta(preview, cfg.fornitore().getId());

        DocumentoAmministrativo acquisito = automazione.conferma(request);

        assertEquals(1, documenti.count());
        assertEquals("CONTABILIZZATA", stato(acquisito));
        Long primaNotaId = primaNotaId(acquisito);
        PrimaNota nota = primeNote.findWithDetailsById(primaNotaId).orElseThrow();
        assertEquals(StatoPrimaNota.CONTABILIZZATA, nota.getStato());
        assertEquals(3, nota.getRighe().size());
        assertEquals(new BigDecimal("122.00"), nota.getRighe().stream()
            .map(RigaPrimaNota::getDare).reduce(BigDecimal.ZERO, BigDecimal::add)
            .add(nota.getRighe().stream().map(RigaPrimaNota::getAvere)
                .reduce(BigDecimal.ZERO, BigDecimal::add)).subtract(new BigDecimal("122.00")));
        assertEquals(new BigDecimal("122.00"), nota.getRighe().stream()
            .map(RigaPrimaNota::getDare).reduce(BigDecimal.ZERO, BigDecimal::add));
        assertEquals(new BigDecimal("122.00"), nota.getRighe().stream()
            .map(RigaPrimaNota::getAvere).reduce(BigDecimal.ZERO, BigDecimal::add));
        assertTrue(nota.getRighe().stream().anyMatch(r -> new BigDecimal("100.00").compareTo(r.getDare()) == 0));
        assertTrue(nota.getRighe().stream().anyMatch(r -> new BigDecimal("22.00").compareTo(r.getDare()) == 0));
        assertEquals(1, primeNote.count());
    }


    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void fatturaVenditaConfigurataGeneraEContabilizzaScritturaQuadrata() throws Exception {
        AnagraficaAmministrativa cliente = new AnagraficaAmministrativa();
        cliente.setDenominazione("Cliente sintetico");
        cliente.setRuolo(AnagraficaAmministrativa.Ruolo.CLIENTE);
        cliente.setPartitaIva("09876543210");
        cliente = anagrafiche.saveAndFlush(cliente);

        ContoContabile crediti = conto("1200", "Crediti clienti", ClasseConto.ATTIVITA, TipoPartitarioConto.CLIENTE);
        ContoContabile ricavi = conto("7000", "Ricavi vendite", ClasseConto.RICAVO, TipoPartitarioConto.NESSUNO);
        ContoContabile ivaDebito = conto("2200", "IVA a debito", ClasseConto.PASSIVITA, TipoPartitarioConto.NESSUNO);
        CausaleContabile causale = new CausaleContabile();
        causale.setCodice("VEND-TEST");
        causale.setDescrizione("Vendita sintetica");
        causale.setTipoDocumento(DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        causale.setAttiva(true);
        causale.setAutocontabilizza(true);
        causale.setAnagrafica(null);
        causale.sostituisciRighe(List.of(
            regola(1, crediti, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.DARE, true),
            regola(2, ricavi, FonteImportoContabile.IMPONIBILE_DOCUMENTO, VersoContabile.AVERE, false),
            regola(3, ivaDebito, FonteImportoContabile.IMPOSTA_DOCUMENTO, VersoContabile.AVERE, false)
        ));
        causali.saveAndFlush(causale);
        creaPeriodoAperto();

        ImportazionePreview preview = parser.analizza(xmlVendita());
        ObjectNode snapshot = mapper.valueToTree(preview);
        snapshot.put("direzioneConfermata", "VENDITA");
        DocumentoRequest documento = new DocumentoRequest(
            DocumentoAmministrativo.Tipo.FATTURA_VENDITA, DocumentoAmministrativo.Stato.REGISTRATO,
            "V-TEST-1", LocalDate.of(2026, 12, 20), null, null,
            new BigDecimal("100.00"), new BigDecimal("22.00"), new BigDecimal("122.00"),
            "EUR", "Fattura sintetica vendita");
        DocumentoAmministrativo acquisito = automazione.conferma(
            new ImportazioneConfermaRequest(documento, mapper.writeValueAsString(snapshot)));

        assertEquals("CONTABILIZZATA", stato(acquisito));
        PrimaNota nota = primeNote.findWithDetailsById(primaNotaId(acquisito)).orElseThrow();
        assertEquals(StatoPrimaNota.CONTABILIZZATA, nota.getStato());
        assertEquals(new BigDecimal("122.00"), nota.getRighe().stream()
            .map(RigaPrimaNota::getDare).reduce(BigDecimal.ZERO, BigDecimal::add));
        assertEquals(new BigDecimal("122.00"), nota.getRighe().stream()
            .map(RigaPrimaNota::getAvere).reduce(BigDecimal.ZERO, BigDecimal::add));
        assertEquals(3, nota.getRighe().size());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void acquistoRiconosceAutomaticamenteFornitoreEsistenteSenzaIdManuale() throws Exception {
        Configurazione cfg = configuraContabilita(true);
        creaPeriodoAperto();
        ImportazionePreview preview = parser.analizza(xmlAcquisto());
        DocumentoAmministrativo acquisito = automazione.conferma(richiesta(preview, null));
        assertEquals("CONTABILIZZATA", stato(acquisito));
        assertNotNull(acquisito.getAnagrafica());
        assertEquals(cfg.fornitore().getId(), documenti.findAllByOrderByDataDocumentoDescIdDesc().get(0).getAnagrafica().getId());
        assertEquals(1, anagrafiche.count());
        assertEquals(1, primeNote.count());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void venditaCreaAutomaticamenteControparteDaIdentificativoFiscale() throws Exception {
        ContoContabile crediti = conto("1200", "Crediti clienti", ClasseConto.ATTIVITA, TipoPartitarioConto.CLIENTE);
        ContoContabile ricavi = conto("7000", "Ricavi vendite", ClasseConto.RICAVO, TipoPartitarioConto.NESSUNO);
        ContoContabile ivaDebito = conto("2200", "IVA a debito", ClasseConto.PASSIVITA, TipoPartitarioConto.NESSUNO);
        CausaleContabile causale = new CausaleContabile();
        causale.setCodice("VEND-GEN");
        causale.setDescrizione("Vendita generica");
        causale.setTipoDocumento(DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        causale.setAttiva(true);
        causale.setAutocontabilizza(true);
        causale.setAnagrafica(null);
        causale.sostituisciRighe(List.of(
            regola(1, crediti, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.DARE, true),
            regola(2, ricavi, FonteImportoContabile.IMPONIBILE_DOCUMENTO, VersoContabile.AVERE, false),
            regola(3, ivaDebito, FonteImportoContabile.IMPOSTA_DOCUMENTO, VersoContabile.AVERE, false)
        ));
        causali.saveAndFlush(causale);
        creaPeriodoAperto();
        ImportazionePreview preview = parser.analizza(xmlVendita());
        ObjectNode snapshot = mapper.valueToTree(preview);
        snapshot.put("direzioneConfermata", "VENDITA");
        DocumentoRequest documento = documentoDaPreview(preview, DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        DocumentoAmministrativo acquisito = automazione.conferma(
            new ImportazioneConfermaRequest(documento, mapper.writeValueAsString(snapshot)));
        assertEquals("CONTABILIZZATA", stato(acquisito));
        AnagraficaAmministrativa controparteCreata = anagrafiche.findAllByOrderByDenominazioneAsc().get(0);
        assertEquals("Cliente sintetico", controparteCreata.getDenominazione());
        assertEquals("09876543210", controparteCreata.getPartitaIva());
        assertEquals(AnagraficaAmministrativa.Ruolo.CLIENTE, controparteCreata.getRuolo());
        assertEquals(controparteCreata.getId(), documenti.findAllByOrderByDataDocumentoDescIdDesc().get(0).getAnagrafica().getId());
        assertEquals(1, anagrafiche.count());
        assertEquals(1, primeNote.count());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void totaleMancanteONonValidoBloccaLaPipelineSenzaBozza() throws Exception {
        configuraContabilita(true);
        creaPeriodoAperto();
        for (String totaleXml : List.of("", "<ImportoTotaleDocumento>NON_NUMERICO</ImportoTotaleDocumento>")) {
            String xml = new String(xmlAcquisto().getBytes(), StandardCharsets.UTF_8)
                .replace("<ImportoTotaleDocumento>122.00</ImportoTotaleDocumento>", totaleXml);
            ImportazionePreview preview = parser.analizza(new MockMultipartFile(
                "file", "totale-incompleto.xml", "application/xml", xml.getBytes(StandardCharsets.UTF_8)));
            ObjectNode snapshot = mapper.valueToTree(preview);
            snapshot.put("direzioneConfermata", "ACQUISTO");
            DocumentoRequest documento = new DocumentoRequest(
                DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO, DocumentoAmministrativo.Stato.REGISTRATO,
                "TOT-INC", LocalDate.of(2026, 12, 20), null, null,
                new BigDecimal("100.00"), new BigDecimal("22.00"), null, "EUR", "Totale incompleto");
            DocumentoAmministrativo acquisito = automazione.conferma(
                new ImportazioneConfermaRequest(documento, mapper.writeValueAsString(snapshot)));
            assertEquals("DA_VERIFICARE", stato(acquisito));
            assertTrue(totaleXml.isEmpty()
                ? motivazione(acquisito).contains("totale documento")
                : motivazione(acquisito).contains("importo non numerico"));
            assertEquals(0, primeNote.count());
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void riepilogoIvaIncompletoBloccaLaPipelineSenzaBozza() throws Exception {
        configuraContabilita(true);
        creaPeriodoAperto();
        String xml = new String(xmlAcquisto().getBytes(), StandardCharsets.UTF_8)
            .replace("<Imposta>22.00</Imposta>", "");
        ImportazionePreview preview = parser.analizza(new MockMultipartFile(
            "file", "iva-incompleta.xml", "application/xml", xml.getBytes(StandardCharsets.UTF_8)));
        ObjectNode snapshot = mapper.valueToTree(preview);
        snapshot.put("direzioneConfermata", "ACQUISTO");
        DocumentoRequest documento = new DocumentoRequest(
            DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO, DocumentoAmministrativo.Stato.REGISTRATO,
            "IVA-INC-1", LocalDate.of(2026, 12, 20), null, null,
            new BigDecimal("100.00"), null, new BigDecimal("122.00"), "EUR", "IVA incompleta");
        DocumentoAmministrativo acquisito = automazione.conferma(
            new ImportazioneConfermaRequest(documento, mapper.writeValueAsString(snapshot)));
        assertEquals("DA_VERIFICARE", stato(acquisito));
        assertTrue(motivazione(acquisito).contains("imposta"));
        assertEquals(0, primeNote.count());
        assertEquals(0, documenti.findAll().stream().filter(d -> d.getDatiEstratti() != null
            && d.getDatiEstratti().contains("primaNotaId")).count());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void configurazioneAssenteBloccaAutomazioneConMotivazioneSenzaCrearePrimaNota() throws Exception {
        ImportazionePreview preview = parser.analizza(xmlAcquisto());
        ImportazioneConfermaRequest request = richiesta(preview, null);

        DocumentoAmministrativo acquisito = automazione.conferma(request);

        assertEquals("DA_VERIFICARE", stato(acquisito));
        assertNotNull(motivazione(acquisito));
        assertTrue(motivazione(acquisito).contains("causale"));
        assertEquals(0, primeNote.count());
        assertEquals(0, conti.count());
        assertEquals(0, causali.count());
        assertEquals(1, anagrafiche.count()); // La controparte viene comunque riconosciuta/creata; manca soltanto la configurazione contabile.
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void retryDopoErroreContabilizzaUnaSolaVoltaEBocciaRetrySuccessivo() throws Exception {
        Configurazione cfg = configuraContabilita(true);
        ImportazionePreview preview = parser.analizza(xmlAcquisto());
        DocumentoAmministrativo acquisito = automazione.conferma(richiesta(preview, cfg.fornitore().getId()));

        assertEquals("DA_VERIFICARE", stato(acquisito));
        assertTrue(motivazione(acquisito).contains("periodo contabile"));
        assertEquals(0, primeNote.count());

        PeriodoContabile periodo = new PeriodoContabile();
        periodo.setAnno(2026);
        periodo.setDataInizio(LocalDate.of(2026, 1, 1));
        periodo.setDataFine(LocalDate.of(2026, 12, 31));
        periodo.setStato(StatoPeriodoContabile.APERTO);
        periodi.saveAndFlush(periodo);

        DocumentoAmministrativo riprovato = automazione.riprova(acquisito.getId());
        Long idNota = primaNotaId(riprovato);
        assertEquals("CONTABILIZZATA", stato(riprovato));
        assertEquals(1, primeNote.count());
        assertThrows(ResponseStatusException.class, () -> automazione.riprova(acquisito.getId()));
        assertEquals(1, primeNote.count());
        assertEquals(StatoPrimaNota.CONTABILIZZATA, primeNote.findById(idNota).orElseThrow().getStato());
    }



    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void httpPayloadUiCompletoConfermaUnificataEIlRetryNonDuplicaDocumentoIva() throws Exception {
        configuraContabilita(false);
        creaPeriodoAperto();
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken("utente-test", "n/a", List.of(
                new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER"))));
        try {
            Long importazioneId = creaImportazioneHttp("http-unificata.xml");
            String payloadUi = """
                {
                  "versioneAttesa": 1,
                  "decisioneIva": {
                    "direzione": "ACQUISTO",
                    "motivo": "Scelta esplicita UI: spesa detraibile",
                    "righe": [{
                      "numeroRiga": 1,
                      "trattamento": "ORDINARIO",
                      "imponibileConfermato": 100.00,
                      "impostaConfermata": 22.00,
                      "percentualeDetraibilita": 100.00,
                      "aliquotaConfermata": 22.00,
                      "classificazione": "SPESA_DETRAIBILE",
                      "ammessaAlMargine": false,
                      "tipoSpesa": "ACCESSORIA_ACQUISTO",
                      "veicoloId": null,
                      "aliquotaMargine": 22.00,
                      "documentoOrigineId": null
                    }],
                    "dataRicezione": "2026-12-21",
                    "dataCompetenzaDetrazione": "2026-12-21"
                  },
                  "prevalidazioneN5": null
                }
                """;
            MockMvc http = mockMvcImportazioni();
            String response = http.perform(post("/api/amministrazione/importazioni/{id}/conferma-unificata", importazioneId)
                    .contentType(MediaType.APPLICATION_JSON).content(payloadUi))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.riepilogoIva.stato").value("VALIDATA"))
                .andReturn().getResponse().getContentAsString();
            Long documentoId = mapper.readTree(response).path("documentoId").asLong();
            assertTrue(documentoId > 0);
            assertEquals(1, documenti.count());
            assertEquals(1, registrazioniIva.count());
            var registrazione = registrazioniIva.findByDocumentoId(documentoId).orElseThrow();
            assertEquals(com.example.gestionale_auto.iva.model.StatoRegistrazioneIva.VALIDATA, registrazione.getStato());
            assertEquals(com.example.gestionale_auto.iva.model.TrattamentoRigaIva.ORDINARIO,
                registrazione.getRighe().get(0).getTrattamento());
            assertEquals(new BigDecimal("100.00"), registrazione.getRighe().get(0).getPercentualeDetraibilita());
            long eventiPrimaRetry = eventiIva.count();
            http.perform(post("/api/amministrazione/importazioni/{id}/conferma-unificata", importazioneId)
                    .contentType(MediaType.APPLICATION_JSON).content(payloadUi))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.riepilogoIva.idempotente").value(true));
            assertEquals(1, documenti.count());
            assertEquals(1, registrazioniIva.count());
            assertEquals(eventiPrimaRetry, eventiIva.count());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void httpSoloDocumentoERetryNonCreanoRegistrazioneIva() throws Exception {
        configuraContabilita(false);
        Long importazioneId = creaImportazioneHttp("http-solo-documento.xml");
        String payload = "{\"versioneAttesa\":1}";
        MockMvc http = mockMvcImportazioni();
        String response = http.perform(post("/api/amministrazione/importazioni/{id}/conferma-fattura", importazioneId)
                .contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(mapper.readTree(response).path("id").asLong() > 0);
        assertEquals(1, documenti.count());
        assertEquals(0, registrazioniIva.count());
        http.perform(post("/api/amministrazione/importazioni/{id}/conferma-fattura", importazioneId)
                .contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isOk());
        assertEquals(1, documenti.count());
        assertEquals(0, registrazioniIva.count());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void httpIgnoraEIdempotenteAlRetry() throws Exception {
        Long importazioneId = creaImportazioneHttp("http-ignora.xml");
        MockMvc http = mockMvcImportazioni();
        http.perform(post("/api/amministrazione/importazioni/{id}/ignora", importazioneId)
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.stato").value("IGNORATA"));
        http.perform(post("/api/amministrazione/importazioni/{id}/ignora", importazioneId)
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.stato").value("IGNORATA"));
        assertEquals(ImportazioneDocumentale.Stato.IGNORATA,
            importazioni.findById(importazioneId).orElseThrow().getStato());
        assertEquals(0, documenti.count());
        assertEquals(0, registrazioniIva.count());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void httpClassificazioneMancanteRestituisceErroreSpecificoSenzaEffetti() throws Exception {
        configuraContabilita(false);
        creaPeriodoAperto();
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken("utente-test", "n/a", List.of(
                new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER"))));
        try {
            Long importazioneId = creaImportazioneHttp("http-classificazione-mancante.xml");
            MockMvc http = mockMvcImportazioni();
            String payloadUi = """
                {
                  "versioneAttesa": 1,
                  "decisioneIva": {
                    "direzione": "ACQUISTO",
                    "motivo": "Scelta non completata",
                    "righe": [{
                      "numeroRiga": 1,
                      "trattamento": "DA_VERIFICARE",
                      "imponibileConfermato": 100.00,
                      "impostaConfermata": 22.00,
                      "percentualeDetraibilita": null,
                      "aliquotaConfermata": 22.00,
                      "classificazione": "DA_VERIFICARE",
                      "ammessaAlMargine": false,
                      "tipoSpesa": "ACCESSORIA_ACQUISTO",
                      "veicoloId": null,
                      "aliquotaMargine": 22.00,
                      "documentoOrigineId": null
                    }],
                    "dataRicezione": "2026-12-21",
                    "dataCompetenzaDetrazione": "2026-12-21"
                  },
                  "prevalidazioneN5": null
                }
                """;
            var failed = http.perform(post("/api/amministrazione/importazioni/{id}/conferma-unificata", importazioneId)
                    .contentType(MediaType.APPLICATION_JSON).content(payloadUi))
                .andExpect(status().isUnprocessableEntity()).andReturn();
            assertInstanceOf(ResponseStatusException.class, failed.getResolvedException());
            assertTrue(((ResponseStatusException) failed.getResolvedException()).getReason()
                .contains("Classificazione IVA non completata alla riga 1"));
            assertEquals(0, documenti.count());
            assertEquals(0, registrazioniIva.count());
            assertEquals(ImportazioneDocumentale.Stato.DA_REVISIONARE,
                importazioni.findById(importazioneId).orElseThrow().getStato());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private Long creaImportazioneHttp(String nome) throws Exception {
        ImportazionePreview preview = parser.analizza(xmlAcquisto());
        ObjectNode root = mapper.valueToTree(preview);
        ObjectNode draft = root.putObject("bozzaFattura");
        draft.put("versione", 1);
        draft.put("direzione", "ACQUISTO");
        draft.set("documento", mapper.valueToTree(documentoDaPreview(preview,
            DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO)));
        ImportazioneDocumentale elemento = new ImportazioneDocumentale();
        elemento.setNomeOriginale(nome);
        elemento.setTipoContenuto("application/xml");
        elemento.setStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
        elemento.setPercorsoStorage("r2:test/" + nome);
        elemento.setSha256("synthetic-" + nome);
        elemento.setAnteprimaJson(mapper.writeValueAsString(root));
        Long id = importazioni.saveAndFlush(elemento).getId();
        when(storage.leggi("r2:test/" + nome)).thenReturn(xmlAcquisto().getBytes());
        when(storage.salva(any())).thenReturn("r2:test/allegato-" + nome);
        return id;
    }

    private MockMvc mockMvcImportazioni() {
        return MockMvcBuilders.standaloneSetup(amministrazioneController).build();
    }

    private void creaPeriodoAperto() {
        PeriodoContabile periodo = new PeriodoContabile();
        periodo.setAnno(2026);
        periodo.setDataInizio(LocalDate.of(2026, 1, 1));
        periodo.setDataFine(LocalDate.of(2026, 12, 31));
        periodo.setStato(StatoPeriodoContabile.APERTO);
        periodi.saveAndFlush(periodo);
    }

    private Configurazione configuraContabilita(boolean autocontabilizza) {
        AnagraficaAmministrativa fornitore = new AnagraficaAmministrativa();
        fornitore.setDenominazione("Fornitore sintetico");
        fornitore.setRuolo(AnagraficaAmministrativa.Ruolo.FORNITORE);
        fornitore.setPartitaIva("01234567890");
        fornitore = anagrafiche.saveAndFlush(fornitore);

        ContoContabile costi = conto("6000", "Costi acquisto", ClasseConto.COSTO, TipoPartitarioConto.NESSUNO);
        ContoContabile iva = conto("1400", "IVA a credito", ClasseConto.ATTIVITA, TipoPartitarioConto.NESSUNO);
        ContoContabile fornitori = conto("4000", "Debiti fornitori", ClasseConto.PASSIVITA, TipoPartitarioConto.FORNITORE);

        CausaleContabile causale = new CausaleContabile();
        causale.setCodice("ACQ-TEST");
        causale.setDescrizione("Acquisto sintetico");
        causale.setTipoDocumento(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        causale.setAttiva(true);
        causale.setAutocontabilizza(autocontabilizza);
        causale.setAnagrafica(fornitore);
        causale.sostituisciRighe(List.of(
            regola(1, costi, FonteImportoContabile.IMPONIBILE_DOCUMENTO, VersoContabile.DARE, false),
            regola(2, iva, FonteImportoContabile.IMPOSTA_DOCUMENTO, VersoContabile.DARE, false),
            regola(3, fornitori, FonteImportoContabile.TOTALE_DOCUMENTO, VersoContabile.AVERE, true)
        ));
        causali.saveAndFlush(causale);
        return new Configurazione(fornitore);
    }

    private ContoContabile conto(String codice, String descrizione, ClasseConto classe, TipoPartitarioConto partitario) {
        ContoContabile conto = new ContoContabile();
        conto.setCodice(codice);
        conto.setDescrizione(descrizione);
        conto.setClasse(classe);
        conto.setTipoPartitario(partitario);
        conto.setMovimentabile(true);
        conto.setAttivo(true);
        return conti.saveAndFlush(conto);
    }

    private RigaCausaleContabile regola(int numero, ContoContabile conto, FonteImportoContabile fonte,
                                         VersoContabile verso, boolean associaAnagrafica) {
        RigaCausaleContabile riga = new RigaCausaleContabile();
        riga.setNumeroRiga(numero);
        riga.setConto(conto);
        riga.setFonteImporto(fonte);
        riga.setVerso(verso);
        riga.setDescrizione("Riga sintetica " + numero);
        riga.setAssociaAnagraficaDocumento(associaAnagrafica);
        return riga;
    }

    private ImportazioneConfermaRequest richiesta(ImportazionePreview preview, Long anagraficaId) throws Exception {
        ObjectNode snapshot = mapper.valueToTree(preview);
        snapshot.put("direzioneConfermata", "ACQUISTO");
        DocumentoRequest documento = documentoDaPreview(preview, DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        return new ImportazioneConfermaRequest(documento, mapper.writeValueAsString(snapshot));
    }

    private DocumentoRequest documentoDaPreview(ImportazionePreview preview, DocumentoAmministrativo.Tipo tipo) {
        var campi = preview.campiDocumento();
        return new DocumentoRequest(
            tipo, DocumentoAmministrativo.Stato.REGISTRATO,
            Objects.toString(campi.get("numero"), null),
            LocalDate.parse(Objects.toString(campi.get("data"))),
            null, null,
            new BigDecimal(Objects.toString(campi.get("imponibile"))),
            new BigDecimal(Objects.toString(campi.get("imposta"))),
            new BigDecimal(Objects.toString(campi.get("totale"))),
            "EUR", "Documento acquisito dai dati estratti");
    }

    private MockMultipartFile xmlAcquisto() {
        String xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <FatturaElettronica versione="FPR12" xmlns="http://ivaservizi.agenziaentrate.gov.it/docs/xsd/fatture/v1.2">
              <FatturaElettronicaHeader>
                <CedentePrestatore><DatiAnagrafici><IdFiscaleIVA><IdPaese>IT</IdPaese><IdCodice>01234567890</IdCodice></IdFiscaleIVA><Anagrafica><Denominazione>Fornitore sintetico</Denominazione></Anagrafica></DatiAnagrafici></CedentePrestatore>
                <CessionarioCommittente><DatiAnagrafici><IdFiscaleIVA><IdPaese>IT</IdPaese><IdCodice>02774460204</IdCodice></IdFiscaleIVA><Anagrafica><Denominazione>M&amp;C AUTO SNC</Denominazione></Anagrafica></DatiAnagrafici></CessionarioCommittente>
              </FatturaElettronicaHeader>
              <FatturaElettronicaBody>
                <DatiGenerali><DatiGeneraliDocumento><TipoDocumento>TD01</TipoDocumento><Divisa>EUR</Divisa><Data>2026-12-20</Data><Numero>A-TEST-1</Numero><ImportoTotaleDocumento>122.00</ImportoTotaleDocumento></DatiGeneraliDocumento></DatiGenerali>
                <DatiBeniServizi><DettaglioLinee><NumeroLinea>1</NumeroLinea><Descrizione>Ricambio sintetico</Descrizione><PrezzoTotale>100.00</PrezzoTotale><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee><DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA><ImponibileImporto>100.00</ImponibileImporto><Imposta>22.00</Imposta></DatiRiepilogo></DatiBeniServizi>
              </FatturaElettronicaBody>
            </FatturaElettronica>
            """;
        return new MockMultipartFile("file", "acquisto.xml", "application/xml", xml.getBytes(StandardCharsets.UTF_8));
    }


    private MockMultipartFile xmlVendita() {
        String xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <FatturaElettronica versione="FPR12" xmlns="http://ivaservizi.agenziaentrate.gov.it/docs/xsd/fatture/v1.2">
              <FatturaElettronicaHeader>
                <CedentePrestatore><DatiAnagrafici><IdFiscaleIVA><IdPaese>IT</IdPaese><IdCodice>02774460204</IdCodice></IdFiscaleIVA><Anagrafica><Denominazione>M&amp;C AUTO SNC</Denominazione></Anagrafica></DatiAnagrafici></CedentePrestatore>
                <CessionarioCommittente><DatiAnagrafici><IdFiscaleIVA><IdPaese>IT</IdPaese><IdCodice>09876543210</IdCodice></IdFiscaleIVA><Anagrafica><Denominazione>Cliente sintetico</Denominazione></Anagrafica></DatiAnagrafici></CessionarioCommittente>
              </FatturaElettronicaHeader>
              <FatturaElettronicaBody>
                <DatiGenerali><DatiGeneraliDocumento><TipoDocumento>TD01</TipoDocumento><Divisa>EUR</Divisa><Data>2026-12-20</Data><Numero>V-TEST-1</Numero><ImportoTotaleDocumento>122.00</ImportoTotaleDocumento></DatiGeneraliDocumento></DatiGenerali>
                <DatiBeniServizi><DettaglioLinee><NumeroLinea>1</NumeroLinea><Descrizione>Vendita sintetica</Descrizione><PrezzoTotale>100.00</PrezzoTotale><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee><DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA><ImponibileImporto>100.00</ImponibileImporto><Imposta>22.00</Imposta></DatiRiepilogo></DatiBeniServizi>
              </FatturaElettronicaBody>
            </FatturaElettronica>
            """;
        return new MockMultipartFile("file", "vendita.xml", "application/xml", xml.getBytes(StandardCharsets.UTF_8));
    }

    private String stato(DocumentoAmministrativo documento) throws Exception {
        return mapper.readTree(documento.getDatiEstratti()).path("automazioneContabile").path("stato").asText();
    }

    private String motivazione(DocumentoAmministrativo documento) throws Exception {
        return mapper.readTree(documento.getDatiEstratti()).path("automazioneContabile").path("motivazione").asText();
    }

    private Long primaNotaId(DocumentoAmministrativo documento) throws Exception {
        return mapper.readTree(documento.getDatiEstratti()).path("automazioneContabile").path("primaNotaId").asLong();
    }

    private record Configurazione(AnagraficaAmministrativa fornitore) {}

    @TestConfiguration
    static class Config {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper().findAndRegisterModules(); }
    }
}
