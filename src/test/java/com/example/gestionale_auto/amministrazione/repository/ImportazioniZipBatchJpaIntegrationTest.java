package com.example.gestionale_auto.amministrazione.repository;

import com.example.gestionale_auto.amministrazione.model.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties={
 "spring.datasource.url=jdbc:h2:mem:zip-batch-b4;MODE=MySQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS gestionale_auto",
 "spring.datasource.username=sa","spring.datasource.password=",
 "spring.datasource.driver-class-name=org.h2.Driver",
 "spring.jpa.hibernate.ddl-auto=create-drop",
 "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
 "spring.jpa.properties.hibernate.default_schema=gestionale_auto"
})
@AutoConfigureTestDatabase(replace=AutoConfigureTestDatabase.Replace.NONE)
class ImportazioniZipBatchJpaIntegrationTest {
 @Autowired private ImportazioneZipBatchRepository batches;
 @Autowired private ImportazioneZipBatchVoceRepository voci;
 @Autowired private ImportazioneZipOrphanScanRepository scans;

 @Test void dedupArchivioShaLeaseScadutoECheckpointEntrySonoPersistenti(){
  var batch=new ImportazioneZipBatch();batch.setHashArchivio("a".repeat(64));batch.setNomeOriginale("archivio.zip");
  batch.setDimensioneBytes(1024);batch.setPercorsoArchivio("reupload-required:"+"a".repeat(64));
  batch.setStato("INTERROTTO");batch.setLeaseToken("old-token");batch.setLeaseScadeIl(Instant.now().minusSeconds(10));
  batch.setCreatoDa("operatore");batch=batches.saveAndFlush(batch);
  var voce=new ImportazioneZipBatchVoce();voce.setBatch(batch);voce.setPercorsoEntry("fatture/a.xml");
  voce.setNomeOriginale("a.xml");voce.setSha256Entry("b".repeat(64));voce.setStato("COMPLETATA");voce.setTentativi(1);
  voci.saveAndFlush(voce);
  var loaded=batches.findByHashArchivio("a".repeat(64)).orElseThrow();
  assertTrue(loaded.getLeaseScadeIl().isBefore(Instant.now()));
  assertEquals("COMPLETATA",voci.findByBatchIdAndPercorsoEntry(loaded.getId(),"fatture/a.xml").orElseThrow().getStato());
  var duplicateEntry=new ImportazioneZipBatchVoce();duplicateEntry.setBatch(loaded);duplicateEntry.setPercorsoEntry("fatture/a.xml");
  duplicateEntry.setNomeOriginale("a.xml");duplicateEntry.setStato("ERRORE");
  assertThrows(DataIntegrityViolationException.class,()->voci.saveAndFlush(duplicateEntry));
  var duplicateArchive=new ImportazioneZipBatch();duplicateArchive.setHashArchivio("a".repeat(64));
  duplicateArchive.setNomeOriginale("same.zip");duplicateArchive.setDimensioneBytes(1024);
  duplicateArchive.setPercorsoArchivio("reupload-required:"+"a".repeat(64));duplicateArchive.setStato("IN_ATTESA");
  duplicateArchive.setCreatoDa("operatore");
  assertThrows(DataIntegrityViolationException.class,()->batches.saveAndFlush(duplicateArchive));
 }

 @Test void orphanAuditReportRimaneDryRunESenzaDelete(){
  var scan=new ImportazioneZipOrphanScan();scan.setOperatore("operatore");scan.setOggettiScansionati(2);
  scan.setRiferimentiDb(1);scan.setCandidatiOrfani(1);scan.setReportSha256("c".repeat(64));
  scan.setReportJson("{\"cancellazioniEseguite\":false,\"candidatiOrfani\":[\"r2:amministrazione/orphan.pdf\"]}");
  var saved=scans.saveAndFlush(scan);var loaded=scans.findById(saved.getId()).orElseThrow();
  assertEquals(1,loaded.getCandidatiOrfani());assertTrue(loaded.getReportJson().contains("\"cancellazioniEseguite\":false"));
 }
}
