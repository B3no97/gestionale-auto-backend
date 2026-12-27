package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ArchiviazioneDocumentiRequest;
import com.example.gestionale_auto.amministrazione.dto.RipristinoDocumentoRequest;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.amministrazione.repository.ImportazioneDocumentaleRepository;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import com.example.gestionale_auto.iva.repository.OperazioneMargineIvaRepository;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.context.TestConfiguration;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = {
 "spring.datasource.url=jdbc:h2:mem:document-archive-h2;MODE=MySQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS gestionale_auto",
 "spring.datasource.username=sa", "spring.datasource.password=",
 "spring.datasource.driver-class-name=org.h2.Driver",
 "spring.jpa.hibernate.ddl-auto=create-drop",
 "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ArchiviazioneDocumentiService.class, ArchiviazioneDocumentiH2IntegrationTest.Config.class})
class ArchiviazioneDocumentiH2IntegrationTest {
 @TestConfiguration static class Config { @Bean ObjectMapper objectMapper(){ return new ObjectMapper(); } }
 @Autowired private ArchiviazioneDocumentiService service;
 @Autowired private DocumentoAmministrativoRepository documenti;
 @Autowired private ImportazioneDocumentaleRepository importazioni;

 @BeforeEach void pulisci() {
  importazioni.deleteAll(); documenti.deleteAll();
 }

 private DocumentoAmministrativo creaDocumento(long id, DocumentoAmministrativo.Stato stato) {
  DocumentoAmministrativo d=new DocumentoAmministrativo();
  d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO); d.setStato(stato);
  d.setNumeroDocumento("ZIP-"+id); d.setDataDocumento(LocalDate.of(2026,6,1));
  d.setTotale(new BigDecimal("122.00")); d.setValuta("EUR");
  d.setDatiEstratti("{\"importazioneCodaId\":"+id+"}");
  return documenti.saveAndFlush(d);
 }

 private ImportazioneDocumentale collega(long id,long documentoId) {
  ImportazioneDocumentale q=new ImportazioneDocumentale();
  q.setNomeOriginale("fattura-"+id+".xml"); q.setTipoContenuto("application/xml");
  q.setDimensioneBytes(100); q.setSha256("sha256-"+id);
  q.setStato(ImportazioneDocumentale.Stato.REGISTRATA); q.setDocumentoId(documentoId);
  return importazioni.saveAndFlush(q);
 }

 @Test void archiviaEsattamente50ImportatiEscludendo3PreesistentiETestConRetryERipristino() {
  for(long id=1;id<=3;id++) creaDocumento(id,DocumentoAmministrativo.Stato.REGISTRATO);
  for(long id=4;id<=53;id++) { var d=creaDocumento(id,DocumentoAmministrativo.Stato.REGISTRATO); collega(id,d.getId()); }
  var test=creaDocumento(54,DocumentoAmministrativo.Stato.ARCHIVIATO);

  List<Long> ids=java.util.stream.LongStream.rangeClosed(4,53).boxed().toList();
  var preview=service.anteprima(ids);
  assertEquals(50,preview.get("documentiRichiesti"));
  assertEquals(50L,((Number)preview.get("archiviabili")).longValue());
  assertEquals(0,preview.get("bloccati"));
  assertEquals(50,preview.get("conCodaImportazione"));

  String token=(String)preview.get("tokenAnteprima");
  var esito=service.archivia(new ArchiviazioneDocumentiRequest(ids,token,"Rimozione controllata del batch ZIP sintetico"));
  assertEquals(50L,((Number)esito.get("archiviati")).longValue());
  assertEquals(50,documenti.findAll().stream().filter(d->ids.contains(d.getId())&&d.getStato()==DocumentoAmministrativo.Stato.ARCHIVIATO).count());
  assertEquals(50,importazioni.findAll().stream().filter(q->q.getStato()==ImportazioneDocumentale.Stato.ARCHIVIATA).count());
  assertEquals(3,documenti.findAll().stream().filter(d->d.getId()<=3&&d.getStato()==DocumentoAmministrativo.Stato.REGISTRATO).count());
  assertEquals(DocumentoAmministrativo.Stato.ARCHIVIATO,documenti.findById(test.getId()).orElseThrow().getStato());

  var retry=service.archivia(new ArchiviazioneDocumentiRequest(ids,token,"Rimozione controllata del batch ZIP sintetico"));
  assertEquals(true,retry.get("retryIdempotente"));

  DocumentoAmministrativo daRipristinare=documenti.findById(ids.get(0)).orElseThrow();
  var restore=service.ripristina(daRipristinare.getId(),new RipristinoDocumentoRequest(
    "Ripristino sintetico per test",daRipristinare.getModificatoIl().toEpochMilli()));
  assertEquals("RIPRISTINATO",restore.get("stato"));
  assertEquals(DocumentoAmministrativo.Stato.REGISTRATO,documenti.findById(daRipristinare.getId()).orElseThrow().getStato());
  assertEquals(ImportazioneDocumentale.Stato.REGISTRATA,importazioni.findAllByDocumentoId(daRipristinare.getId()).get(0).getStato());
 }
}
