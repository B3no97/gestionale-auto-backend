package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.*;
import com.example.gestionale_auto.amministrazione.model.*;
import com.example.gestionale_auto.amministrazione.repository.*;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.iva.repository.*;
import com.example.gestionale_auto.iva.model.RegistrazioneIva;
import com.example.gestionale_auto.iva.model.StatoRegistrazioneIva;
import com.example.gestionale_auto.amministrazione.dto.ImportazionePreview;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.util.Map;
import java.util.function.Consumer;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = {
 "spring.datasource.url=jdbc:h2:mem:documenti-archive-batch;MODE=MySQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS gestionale_auto",
 "spring.datasource.username=sa", "spring.datasource.password=",
 "spring.datasource.driver-class-name=org.h2.Driver",
 "spring.jpa.hibernate.ddl-auto=create-drop",
 "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ArchiviazioneDocumentiService.class, CodaImportazioniService.class, com.example.gestionale_auto.iva.service.RegistrazioneIvaService.class, ArchiviazioneDocumentiH2IntegrationTest.JsonConfig.class})
class ArchiviazioneDocumentiH2IntegrationTest {
 @TestConfiguration static class JsonConfig { @Bean ObjectMapper objectMapper() { return new ObjectMapper(); } }
 @Autowired private ArchiviazioneDocumentiService service;
 @Autowired private com.example.gestionale_auto.iva.service.RegistrazioneIvaService registrazioneIvaService;
 @Autowired private CodaImportazioniService codaService;
 @MockBean private ImportazioneDocumentoService parser;
 @MockBean private ImportazioneZipService zip;
 @MockBean private ImportazioneAutomaticaService automazione;
 @MockBean private StorageDocumentiService storage;
 @MockBean private com.example.gestionale_auto.iva.service.ProtocolloIvaService protocolliIva;
 @MockBean private com.example.gestionale_auto.iva.service.ApprovazioneAggregataIvaService approvazioneAggregataIva;
 @Autowired private DocumentoAmministrativoRepository documenti;
 @Autowired private ImportazioneDocumentaleRepository importazioni;
 @Autowired private AllegatoAmministrativoRepository allegati;
 @Autowired private RegistrazioneIvaRepository registrazioni;
 @Autowired private EventoRegistrazioneIvaRepository eventiRegistrazioni;
 @Autowired private OperazioneMargineIvaRepository margine;
 @Autowired private PrimaNotaRepository primeNote;
 @Autowired private AnagraficaAmministrativaRepository anagrafiche;

 @BeforeEach void pulizia() {
  primeNote.deleteAll(); margine.deleteAll(); eventiRegistrazioni.deleteAll(); registrazioni.deleteAll(); allegati.deleteAll();
  importazioni.deleteAll(); documenti.deleteAll(); anagrafiche.deleteAll();
 }



 @Test
 @Transactional(propagation = Propagation.NOT_SUPPORTED)
 void anteprimaZipRiporta50Xml50MetadatiIgnoratiSenzaScrivereCoda() throws Exception {
  MockMultipartFile archivio = new MockMultipartFile("file", "fatture.zip", "application/zip",
      "zip-sintetico-50".getBytes(java.nio.charset.StandardCharsets.UTF_8));
  when(zip.processa(any(MultipartFile.class), any())).thenReturn(
      new ImportazioneZipService.Statistiche(100, 50, 50, 50, 0, 51200, 10485760));
  var result = codaService.anteprimaZip(archivio);
  assertEquals(100, result.entries());
  assertEquals(50, result.fileXml());
  assertEquals(50, result.metadataIgnorati());
  assertEquals(50, result.documentiAnalizzati());
  assertEquals(0, result.errori());
  assertEquals(0, importazioni.count());
 }

 @Test
 @Transactional(propagation = Propagation.NOT_SUPPORTED)
 void stessoZipEConsentitoDopoArchiveMaBloccatoSeDocumentoRestaAttivo() throws Exception {
  byte[] xml = "<FatturaElettronica/>".getBytes(java.nio.charset.StandardCharsets.UTF_8);
  byte[] zipBytes = "zip-sintetico".getBytes(java.nio.charset.StandardCharsets.UTF_8);
  MockMultipartFile archivio = new MockMultipartFile("file", "fatture.zip", "application/zip", zipBytes);
  MockMultipartFile xmlFile = new MockMultipartFile("file", "fattura.xml", "application/xml", xml);
  ImportazionePreview previewZip = new ImportazionePreview("XML_FATTURAPA", "XML", "FATTURA_ACQUISTO",
      new java.util.LinkedHashMap<>(), Map.of(), Map.of(), List.of(), List.of(), List.of(), Map.of(), null, List.of());
  when(storage.salva(any(MultipartFile.class))).thenReturn("/private/xml/reimport.xml");
  doAnswer(invocation -> {
   Consumer<ImportazioneZipService.VoceZip> consumer = invocation.getArgument(1);
   consumer.accept(new ImportazioneZipService.VoceZip("fattura.xml", "fattura.xml", xmlFile, previewZip, null));
   return new ImportazioneZipService.Statistiche(1, 1, 0, 1, 0, xml.length, xml.length);
  }).when(zip).processa(any(MultipartFile.class), any());

  var primaAcquisizione = codaService.acquisisciZip(archivio);
  assertEquals(1, primaAcquisizione.size());
  Long queueId = primaAcquisizione.get(0).id();
  String xmlHash = primaAcquisizione.get(0).sha256();

  DocumentoAmministrativo documento = new DocumentoAmministrativo();
  documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
  documento.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
  documento.setNumeroDocumento("ZIP-REIMPORT-1");
  documento.setDataDocumento(LocalDate.of(2026, 6, 1));
  documento.setTotale(new BigDecimal("122.00"));
  documento.setValuta("EUR");
  documento.setDatiEstratti("{\"importazioneCodaId\":" + queueId
      + ",\"importazioneCodaSha256\":\"" + xmlHash + "\"}");
  documento = documenti.saveAndFlush(documento);
  ImportazioneDocumentale q = importazioni.findById(queueId).orElseThrow();
  q.setStato(ImportazioneDocumentale.Stato.REGISTRATA);
  q.setDocumentoId(documento.getId());
  q.setPercorsoStorage(null);
  importazioni.saveAndFlush(q);

  var previewArchive = service.anteprima(new ArchiviazioneDocumentiPreviewRequest(List.of(documento.getId()), null));
  assertEquals(1, previewArchive.archiviabili());
  service.esegui(new ArchiviazioneDocumentiExecuteRequest(List.of(documento.getId()), null,
      previewArchive.previewToken(), "Test reimport dopo soft archive", java.util.UUID.randomUUID().toString(), null));
  assertEquals(DocumentoAmministrativo.Stato.ARCHIVIATO, documenti.findById(documento.getId()).orElseThrow().getStato());

  var secondaAcquisizione = codaService.acquisisciZip(archivio);
  assertEquals(1, secondaAcquisizione.size());
  assertNotEquals(queueId, secondaAcquisizione.get(0).id());
  assertEquals(xmlHash, secondaAcquisizione.get(0).sha256());
  assertEquals(2, importazioni.findAllBySha256(xmlHash).size());
  assertEquals(1, importazioni.findAllBySha256(xmlHash).stream()
      .filter(x -> x.getStato() == ImportazioneDocumentale.Stato.ARCHIVIATA).count());
  assertEquals(1, importazioni.findAllBySha256(xmlHash).stream()
      .filter(x -> x.getStato() == ImportazioneDocumentale.Stato.DA_REVISIONARE).count());
  Long documentoIdRipristino = documento.getId();
  var restoreBlocked = assertThrows(org.springframework.web.server.ResponseStatusException.class,
      () -> service.ripristina(documentoIdRipristino, new RipristinoDocumentoRequest("Tentativo con reimport pendente")));
  assertEquals(409, restoreBlocked.getStatusCode().value());
  assertEquals(DocumentoAmministrativo.Stato.ARCHIVIATO,
      documenti.findById(documento.getId()).orElseThrow().getStato());

  // Se lo stesso documento torna attivo, la stessa entry non deve creare una terza coda.
  DocumentoAmministrativo riattivo = documenti.findById(documento.getId()).orElseThrow();
  riattivo.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
  documenti.saveAndFlush(riattivo);
  q = importazioni.findById(queueId).orElseThrow();
  q.setStato(ImportazioneDocumentale.Stato.REGISTRATA);
  importazioni.saveAndFlush(q);
  var duplicatoAttivo = codaService.acquisisciZip(archivio);
  assertTrue(java.util.Set.of(queueId, secondaAcquisizione.get(0).id()).contains(duplicatoAttivo.get(0).id()));
  assertEquals(2, importazioni.findAllBySha256(xmlHash).size());
 }


 @Test
 @Transactional(propagation = Propagation.NOT_SUPPORTED)
 void segnalaAnagraficheUsateEOgniPossibileOrfanaSenzaCancellarle() {
  AnagraficaAmministrativa anagrafica = new AnagraficaAmministrativa();
  anagrafica.setDenominazione("Controparte H2");
  anagrafica.setRuolo(AnagraficaAmministrativa.Ruolo.FORNITORE);
  anagrafica = anagrafiche.saveAndFlush(anagrafica);
  java.util.ArrayList<Long> ids = new java.util.ArrayList<>();
  for (int i = 1; i <= 2; i++) {
   DocumentoAmministrativo d = new DocumentoAmministrativo();
   d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
   d.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
   d.setNumeroDocumento("ANAG-" + i); d.setDataDocumento(LocalDate.of(2026, 6, i));
   d.setTotale(new BigDecimal("100.00")); d.setValuta("EUR"); d.setAnagrafica(anagrafica);
   d.setDatiEstratti("{}"); d = documenti.saveAndFlush(d);
   ImportazioneDocumentale q = new ImportazioneDocumentale();
   q.setNomeOriginale("anag-" + i + ".xml"); q.setTipoContenuto("application/xml");
   q.setDimensioneBytes(100); q.setSha256(String.format("%064x", 800 + i));
   q.setStato(ImportazioneDocumentale.Stato.REGISTRATA); q.setDocumentoId(d.getId());
   importazioni.saveAndFlush(q); ids.add(d.getId());
  }
  var uno = service.anteprima(new ArchiviazioneDocumentiPreviewRequest(List.of(ids.get(0)), null));
  assertEquals("UTILIZZATA_DA_ALTRI_DOCUMENTI", uno.anagrafiche().get(0).esito());
  assertEquals(1, uno.anagrafiche().get(0).documentiAttiviFuoriSelezione());
  var tutti = service.anteprima(new ArchiviazioneDocumentiPreviewRequest(ids, null));
  assertEquals("POSSIBILE_ORFANA_NON_VERIFICATA_ALTRI_COLLEGAMENTI", tutti.anagrafiche().get(0).esito());
  assertTrue(anagrafiche.existsById(anagrafica.getId()));
 }


 @Test
 @Transactional(propagation = Propagation.NOT_SUPPORTED)
 void bloccaIvaValidataEConsenteSnapshotLegacyDopoStornoConRetryIdempotente() throws Exception {
  DocumentoAmministrativo d = new DocumentoAmministrativo();
  d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
  d.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
  d.setNumeroDocumento("LEGACY-STORNO-IVA");
  d.setDataDocumento(LocalDate.of(2027, 1, 1));
  d.setTotale(new BigDecimal("122.00"));
  d.setValuta("EUR");
  d.setDatiEstratti("""
      {"revisioneIva":{"stato":"CONFERMATA_STAGING"},
       "auditRevisioneIva":[{"azione":"CONFERMA","utente":"test"}]}
      """);
  d = documenti.saveAndFlush(d);
  ImportazioneDocumentale q = new ImportazioneDocumentale();
  q.setNomeOriginale("legacy-storno.xml"); q.setTipoContenuto("application/xml");
  q.setDimensioneBytes(100); q.setSha256("b".repeat(64));
  q.setStato(ImportazioneDocumentale.Stato.REGISTRATA); q.setDocumentoId(d.getId());
  importazioni.saveAndFlush(q);

  RegistrazioneIva iva = new RegistrazioneIva();
  iva.setDocumento(d); iva.setDataRegistrazione(d.getDataDocumento());
  iva.setDirezione(RegistrazioneIva.Direzione.ACQUISTO);
  iva.setStato(StatoRegistrazioneIva.VALIDATA);
  registrazioni.saveAndFlush(iva);

  var bloccata = service.anteprima(new ArchiviazioneDocumentiPreviewRequest(List.of(d.getId()), null));
  assertEquals(0, bloccata.archiviabili());
  assertTrue(bloccata.elementi().get(0).blocchi().stream()
      .anyMatch(x -> x.contains("registrazione IVA non stornata")));

  // Simula lo stato reale storico del documento #90004: snapshot confermato legacy,
  // registrazione persistente già stornata, senza migrazione o riscrittura manuale.
  iva.setStato(StatoRegistrazioneIva.STORNATA);
  registrazioni.saveAndFlush(iva);

  var consentita = service.anteprima(new ArchiviazioneDocumentiPreviewRequest(List.of(d.getId()), null));
  assertEquals(1, consentita.archiviabili());
  assertTrue(consentita.elementi().get(0).blocchi().isEmpty());
  String operationId = UUID.randomUUID().toString();
  var eseguita = service.esegui(new ArchiviazioneDocumentiExecuteRequest(List.of(d.getId()), null,
      consentita.previewToken(), "Storno già completato; archiviazione documento legacy", operationId, null));
  assertEquals(1, eseguita.archiviati());

  var retryPreview = service.anteprima(new ArchiviazioneDocumentiPreviewRequest(List.of(d.getId()), null));
  var retry = service.esegui(new ArchiviazioneDocumentiExecuteRequest(List.of(d.getId()), null,
      retryPreview.previewToken(), "Storno già completato; archiviazione documento legacy", operationId, null));
  assertEquals(1, retry.giaArchiviati());
  assertEquals(0, retry.errori());

  DocumentoAmministrativo archiviato = documenti.findById(d.getId()).orElseThrow();
  JsonNode snapshot = new ObjectMapper().readTree(archiviato.getDatiEstratti());
  assertEquals("CONFERMATA_STAGING", snapshot.path("revisioneIva").path("stato").asText(),
      "Lo snapshot legacy storico non viene cancellato o riscritto durante l'archiviazione.");
  assertEquals(1, snapshot.path("auditRevisioneIva").size());
  assertEquals(1, snapshot.path("auditArchiviazioneDocumenti").size());
  assertEquals(StatoRegistrazioneIva.STORNATA, registrazioni.findByDocumentoId(d.getId()).orElseThrow().getStato());
 }

 @Test
 @Transactional(propagation = Propagation.NOT_SUPPORTED)
 void stornoRegistrazioneRealeAggiornaSnapshotEConsenteArchiviazione() throws Exception {
  DocumentoAmministrativo d = new DocumentoAmministrativo();
  d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
  d.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
  d.setNumeroDocumento("STORNO-IVA-INTEGRATO");
  d.setDataDocumento(LocalDate.of(2027, 1, 1));
  d.setTotale(new BigDecimal("122.00")); d.setValuta("EUR");
  d.setDatiEstratti("""
      {"revisioneIva":{"stato":"CONFERMATA_STAGING"},
       "auditRevisioneIva":[{"azione":"CONFERMA","utente":"test"}]}
      """);
  d = documenti.saveAndFlush(d);
  ImportazioneDocumentale q = new ImportazioneDocumentale();
  q.setNomeOriginale("storno-iva.xml"); q.setTipoContenuto("application/xml");
  q.setDimensioneBytes(100); q.setSha256("c".repeat(64));
  q.setStato(ImportazioneDocumentale.Stato.REGISTRATA); q.setDocumentoId(d.getId());
  importazioni.saveAndFlush(q);

  RegistrazioneIva iva = new RegistrazioneIva();
  iva.setDocumento(d); iva.setDataRegistrazione(d.getDataDocumento());
  iva.setDirezione(RegistrazioneIva.Direzione.ACQUISTO);
  iva.setStato(StatoRegistrazioneIva.VALIDATA);
  iva = registrazioni.saveAndFlush(iva);

  var prima = service.anteprima(new ArchiviazioneDocumentiPreviewRequest(List.of(d.getId()), null));
  assertEquals(0, prima.archiviabili());
  assertTrue(prima.elementi().get(0).blocchi().stream()
      .anyMatch(x -> x.contains("registrazione IVA non stornata")));

  var storno = registrazioneIvaService.storna(iva.getId(), "Storno protocollo sintetico");
  assertEquals(StatoRegistrazioneIva.STORNATA, storno.stato());
  DocumentoAmministrativo aggiornato = documenti.findById(d.getId()).orElseThrow();
  JsonNode snapshotStorno = new ObjectMapper().readTree(aggiornato.getDatiEstratti());
  assertEquals("STORNATA_STAGING", snapshotStorno.path("revisioneIva").path("stato").asText());
  assertEquals(1, snapshotStorno.path("auditRevisioneIva").size());
  assertEquals("STORNO", snapshotStorno.path("auditRegistrazioneIva").get(0).path("azione").asText());

  var dopo = service.anteprima(new ArchiviazioneDocumentiPreviewRequest(List.of(d.getId()), null));
  assertEquals(1, dopo.archiviabili());
  var esito = service.esegui(new ArchiviazioneDocumentiExecuteRequest(List.of(d.getId()), null,
      dopo.previewToken(), "Storno IVA completato", UUID.randomUUID().toString(), null));
  assertEquals(1, esito.archiviati());
  assertEquals(DocumentoAmministrativo.Stato.ARCHIVIATO,
      documenti.findById(d.getId()).orElseThrow().getStato());
 }

 @Test
 @Transactional(propagation = Propagation.NOT_SUPPORTED)
 void batchParzialeArchiviaSoloIlDocumentoSenzaCollegamentiAttivi() {
  java.util.ArrayList<Long> ids = new java.util.ArrayList<>();
  for (int i = 1; i <= 2; i++) {
   DocumentoAmministrativo d = new DocumentoAmministrativo();
   d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
   d.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
   d.setNumeroDocumento("PART-" + i); d.setDataDocumento(LocalDate.of(2026, 6, i));
   d.setTotale(new BigDecimal("100.00")); d.setValuta("EUR"); d.setDatiEstratti("{}");
   d = documenti.saveAndFlush(d);
   ImportazioneDocumentale q = new ImportazioneDocumentale();
   q.setNomeOriginale("part-" + i + ".xml"); q.setTipoContenuto("application/xml");
   q.setDimensioneBytes(100); q.setSha256(String.format("%064x", 900 + i));
   q.setStato(ImportazioneDocumentale.Stato.REGISTRATA); q.setDocumentoId(d.getId());
   importazioni.saveAndFlush(q); ids.add(d.getId());
   if (i == 2) {
    com.example.gestionale_auto.iva.model.RegistrazioneIva iva = new com.example.gestionale_auto.iva.model.RegistrazioneIva();
    iva.setDocumento(d); iva.setDataRegistrazione(d.getDataDocumento());
    iva.setDirezione(com.example.gestionale_auto.iva.model.RegistrazioneIva.Direzione.ACQUISTO);
    iva.setStato(com.example.gestionale_auto.iva.model.StatoRegistrazioneIva.VALIDATA);
    registrazioni.saveAndFlush(iva);
   }
  }
  var preview = service.anteprima(new ArchiviazioneDocumentiPreviewRequest(ids, null));
  assertEquals(1, preview.archiviabili());
  assertEquals(1, preview.bloccati());
  var result = service.esegui(new ArchiviazioneDocumentiExecuteRequest(ids, null, preview.previewToken(),
      "Batch sintetico con un collegamento fiscale bloccante", UUID.randomUUID().toString(), null));
  assertEquals(1, result.archiviati());
  assertEquals(1, result.bloccati());
  assertEquals(DocumentoAmministrativo.Stato.ARCHIVIATO, documenti.findById(ids.get(0)).orElseThrow().getStato());
  assertEquals(DocumentoAmministrativo.Stato.REGISTRATO, documenti.findById(ids.get(1)).orElseThrow().getStato());
 }

 @Test
 @Transactional(propagation = Propagation.NOT_SUPPORTED)
 void anteprimaDistingueEsattamente50ImportatiDaTreManualiEUnTestArchiviato() {
  List<Long> selezione = creaScenario50PiuQuattro();
  var preview = service.anteprima(new ArchiviazioneDocumentiPreviewRequest(selezione, null));
  assertEquals(54, preview.selezionati());
  assertEquals(50, preview.archiviabili());
  assertEquals(4, preview.bloccati());
  assertEquals(new BigDecimal("6100.00"), preview.totaleArchiviabile());
  assertEquals(50, preview.elementi().stream().filter(e -> e.blocchi().isEmpty()).count());
  assertEquals(3, preview.elementi().stream().filter(e -> selezione.subList(50, 53).contains(e.documentoId()) && e.blocchi().stream().anyMatch(x -> x.contains("Origine importazione"))).count());
  assertTrue(preview.elementi().stream().filter(e -> e.documentoId().equals(selezione.get(53))).findFirst().orElseThrow().blocchi().stream().anyMatch(x -> x.contains("TEST")));
 }

 @Test
 @Transactional(propagation = Propagation.NOT_SUPPORTED)
 void archiviaBatch50ConAuditEStatiCodaSenzaCancellareAllegati() {
  List<Long> ids = creaScenario50PiuQuattro().subList(0, 50);
  var preview = service.anteprima(new ArchiviazioneDocumentiPreviewRequest(ids, null));
  String operazioneId = UUID.randomUUID().toString();
  var esito = service.esegui(new ArchiviazioneDocumentiExecuteRequest(ids, null, preview.previewToken(),
      "Reimport controllato del pacchetto ZIP", operazioneId, "ARCHIVIA 50 DOCUMENTI"));
  assertEquals(50, esito.archiviati());
  var retryPreview = service.anteprima(new ArchiviazioneDocumentiPreviewRequest(ids, null));
  var retry = service.esegui(new ArchiviazioneDocumentiExecuteRequest(ids, null, retryPreview.previewToken(),
      "Reimport controllato del pacchetto ZIP", operazioneId, "ARCHIVIA 50 DOCUMENTI"));
  assertEquals(50, retry.giaArchiviati());
  assertEquals(0, retry.errori());
  assertEquals(0, esito.bloccati());
  assertEquals(50, documenti.findAllById(ids).stream()
      .filter(d -> d.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO).count());
  assertEquals(50, importazioni.findAllByDocumentoIdIn(ids).stream()
      .filter(i -> i.getStato() == ImportazioneDocumentale.Stato.ARCHIVIATA).count());
  assertTrue(documenti.findById(ids.get(0)).orElseThrow().getDatiEstratti().contains("auditArchiviazioneDocumenti"));
 }

 @Test
 @Transactional(propagation = Propagation.NOT_SUPPORTED)
 void previewStaleBloccaEsecuzioneDopoModificaDelDocumento() {
  List<Long> ids = creaScenario50PiuQuattro().subList(0, 1);
  var preview = service.anteprima(new ArchiviazioneDocumentiPreviewRequest(ids, null));
  DocumentoAmministrativo d = documenti.findById(ids.get(0)).orElseThrow();
  d.setDescrizione("modifica successiva alla preview");
  documenti.saveAndFlush(d);
  var error = assertThrows(org.springframework.web.server.ResponseStatusException.class, () ->
      service.esegui(new ArchiviazioneDocumentiExecuteRequest(ids, null, preview.previewToken(),
          "Motivo", UUID.randomUUID().toString(), null)));
  assertEquals(409, error.getStatusCode().value());
  assertNotEquals(DocumentoAmministrativo.Stato.ARCHIVIATO, documenti.findById(ids.get(0)).orElseThrow().getStato());
 }

 @Test
 @Transactional(propagation = Propagation.NOT_SUPPORTED)
 void ripristinoControllatoRipristinaDocumentoECodaConAudit() {
  Long id = creaScenario50PiuQuattro().get(0);
  var preview = service.anteprima(new ArchiviazioneDocumentiPreviewRequest(List.of(id), null));
  service.esegui(new ArchiviazioneDocumentiExecuteRequest(List.of(id), null, preview.previewToken(),
      "Rimozione sintetica", UUID.randomUUID().toString(), null));
  var result = service.ripristina(id, new RipristinoDocumentoRequest("Ripristino di test H2"));
  assertEquals("REGISTRATO", result.get("stato"));
  assertEquals(DocumentoAmministrativo.Stato.REGISTRATO, documenti.findById(id).orElseThrow().getStato());
  assertEquals(ImportazioneDocumentale.Stato.REGISTRATA, importazioni.findAllByDocumentoId(id).get(0).getStato());
  assertTrue(documenti.findById(id).orElseThrow().getDatiEstratti().contains("RIPRISTINO"));
 }


 @Test
 @Transactional(propagation = Propagation.NOT_SUPPORTED)
 void archiviaSeparatamente50ErroriCodaSenzaToccareDocumenti() throws Exception {
  java.util.ArrayList<Long> ids = new java.util.ArrayList<>();
  ObjectMapper mapper = new ObjectMapper();
  for (int i = 1; i <= 50; i++) {
   ImportazioneDocumentale q = new ImportazioneDocumentale();
   q.setNomeOriginale("errore-" + i + ".xml");
   q.setTipoContenuto("application/xml");
   q.setDimensioneBytes(0);
   q.setStato(ImportazioneDocumentale.Stato.ERRORE);
   q.setErrore("XML non leggibile");
   var metadata = mapper.createObjectNode();
   metadata.putObject("_vectoMetadata").put("origine", "ZIP").put("batchId", "zip-batch-test");
   q.setAnteprimaJson(mapper.writeValueAsString(metadata));
   ids.add(importazioni.saveAndFlush(q).getId());
  }
  var preview = service.anteprimaCoda(new ArchiviazioneCodaPreviewRequest(ids, "zip-batch-test"));
  assertEquals(50, preview.archiviabili());
  assertEquals(0, preview.bloccati());
  var result = service.archiviaCoda(new ArchiviazioneCodaExecuteRequest(ids, "zip-batch-test",
      preview.previewToken(), "Pulizia separata degli errori del batch", UUID.randomUUID().toString(),
      "ARCHIVIA 50 ELEMENTI CODA"));
  assertEquals(50, result.archiviati());
  assertEquals(50, importazioni.findAllById(ids).stream()
      .filter(q -> q.getStato() == ImportazioneDocumentale.Stato.ARCHIVIATA).count());
  assertEquals(0, documenti.count());
 }

 private List<Long> creaScenario50PiuQuattro() {
  List<Long> ids = new java.util.ArrayList<>();
  for (int i = 1; i <= 54; i++) {
   DocumentoAmministrativo d = new DocumentoAmministrativo();
   d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
   d.setStato(i == 54 ? DocumentoAmministrativo.Stato.ARCHIVIATO : DocumentoAmministrativo.Stato.REGISTRATO);
   d.setNumeroDocumento(i == 54 ? "TEST-ARCHIVIATO" : "ZIP-" + i);
   d.setDataDocumento(LocalDate.of(2026, 6, 1).plusDays(i));
   d.setTotale(new BigDecimal("122.00"));
   d.setValuta("EUR");
   d.setDatiEstratti("{}");
   d = documenti.saveAndFlush(d);
   ids.add(d.getId());
   if (i <= 50) {
    ImportazioneDocumentale q = new ImportazioneDocumentale();
    q.setNomeOriginale("fattura-" + i + ".xml");
    q.setTipoContenuto("application/xml");
    q.setDimensioneBytes(1024);
    q.setSha256(String.format("%064x", i));
    q.setStato(ImportazioneDocumentale.Stato.REGISTRATA);
    q.setDocumentoId(d.getId());
    importazioni.saveAndFlush(q);
   }
  }
  return ids;
 }
}
