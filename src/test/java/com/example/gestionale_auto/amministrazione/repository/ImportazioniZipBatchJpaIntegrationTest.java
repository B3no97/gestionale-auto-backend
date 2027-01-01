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

 private ImportazioneZipBatch batch(String hash){
  var b=new ImportazioneZipBatch();b.setHashArchivio(hash);b.setNomeOriginale("archivio.zip");
  b.setDimensioneBytes(1024);b.setPercorsoArchivio("reupload-required:"+hash);
  b.setStato("INTERROTTO");b.setLeaseToken("old-token");b.setLeaseScadeIl(Instant.now().minusSeconds(10));
  b.setCreatoDa("operatore");return b;
 }

 @Test void dedupArchivioShaELeaseScadutoSonoPersistenti(){
  var saved=batches.saveAndFlush(batch("a".repeat(64)));
  var loaded=batches.findByHashArchivio("a".repeat(64)).orElseThrow();
  assertEquals(saved.getId(),loaded.getId());assertTrue(loaded.getLeaseScadeIl().isBefore(Instant.now()));
  assertThrows(DataIntegrityViolationException.class,()->batches.saveAndFlush(batch("a".repeat(64))));
 }

 @Test void checkpointEntryUnivocoPerBatchEPath(){
  var b=batches.saveAndFlush(batch("b".repeat(64)));
  var voce=new ImportazioneZipBatchVoce();voce.setBatch(b);voce.setPercorsoEntry("fatture/a.xml");
  voce.setNomeOriginale("a.xml");voce.setSha256Entry("c".repeat(64));voce.setStato("COMPLETATA");voce.setTentativi(1);
  voci.saveAndFlush(voce);
  assertEquals("COMPLETATA",voci.findByBatchIdAndPercorsoEntry(b.getId(),"fatture/a.xml").orElseThrow().getStato());
  var duplicate=new ImportazioneZipBatchVoce();duplicate.setBatch(b);duplicate.setPercorsoEntry("fatture/a.xml");
  duplicate.setNomeOriginale("a.xml");duplicate.setStato("ERRORE");
  assertThrows(DataIntegrityViolationException.class,()->voci.saveAndFlush(duplicate));
 }

 @Test void orphanAuditReportRimaneDryRunESenzaDelete(){
  var scan=new ImportazioneZipOrphanScan();scan.setOperatore("operatore");scan.setOggettiScansionati(2);
  scan.setRiferimentiDb(1);scan.setCandidatiOrfani(1);scan.setReportSha256("d".repeat(64));
  scan.setReportJson("{\"cancellazioniEseguite\":false,\"candidatiOrfani\":[\"r2:amministrazione/orphan.pdf\"]}");
  var saved=scans.saveAndFlush(scan);var loaded=scans.findById(saved.getId()).orElseThrow();
  assertEquals(1,loaded.getCandidatiOrfani());assertTrue(loaded.getReportJson().contains("\"cancellazioniEseguite\":false"));
 }
}
