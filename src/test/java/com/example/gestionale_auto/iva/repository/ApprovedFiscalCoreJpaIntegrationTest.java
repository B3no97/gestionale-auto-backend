package com.example.gestionale_auto.iva.repository;
import com.example.gestionale_auto.iva.model.*;
import org.junit.jupiter.api.Test; import org.springframework.beans.factory.annotation.Autowired; import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase; import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest; import org.springframework.dao.DataIntegrityViolationException; import org.springframework.transaction.PlatformTransactionManager; import org.springframework.transaction.annotation.Propagation; import org.springframework.transaction.annotation.Transactional; import org.springframework.transaction.support.TransactionTemplate; import java.util.concurrent.CyclicBarrier; import java.util.concurrent.Executors; import java.util.concurrent.TimeUnit;
import java.math.BigDecimal; import java.time.Instant; import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;
@DataJpaTest(properties={"spring.datasource.url=jdbc:h2:mem:approved-fiscal-core;MODE=MySQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS gestionale_auto","spring.datasource.username=sa","spring.datasource.password=","spring.datasource.driver-class-name=org.h2.Driver","spring.jpa.hibernate.ddl-auto=create-drop","spring.jpa.database-platform=org.hibernate.dialect.H2Dialect","spring.jpa.properties.hibernate.default_schema=gestionale_auto"})
@AutoConfigureTestDatabase(replace=AutoConfigureTestDatabase.Replace.NONE)
class ApprovedFiscalCoreJpaIntegrationTest {
 @Autowired private OperazioneIdempotenteIvaRepository idempotenza;
 @Autowired private RiconciliazioneAccontoIvaRepository acconti;
 @Autowired private ProvaPagamentoDocumentoRepository prove;
 @Autowired private com.example.gestionale_auto.amministrazione.repository.ImportazioneZipBatchRepository zipBatches;
 @Autowired private com.example.gestionale_auto.amministrazione.repository.ImportazioneZipBatchVoceRepository zipVoci;
 @Autowired private com.example.gestionale_auto.amministrazione.repository.ImportazioneZipOrphanScanRepository orphanScans;
 @Autowired private PlatformTransactionManager transactionManager;
 @Test void idempotenzaPersistitaERilettaSuH2(){var e=new OperazioneIdempotenteIva();e.setAmbito("TEST_B2");e.setChiave("key-1");e.setHashRichiesta("a".repeat(64));e.setStato("COMPLETATA");e.setTipoRisposta("java.util.Map");e.setRispostaJson("{\"esito\":\"ok\"}");e.setCreataIl(Instant.now());var saved=idempotenza.saveAndFlush(e);idempotenza.flush();var loaded=idempotenza.findByAmbitoAndChiave("TEST_B2","key-1").orElseThrow();assertEquals(saved.getId(),loaded.getId());assertEquals("{\"esito\":\"ok\"}",loaded.getRispostaJson());}
 @Test void collisionePrimaScritturaChiaveIdempotenzaVieneRifiutataDaVincoloUnivocoH2(){
  var first=new OperazioneIdempotenteIva();first.setAmbito("RACE");first.setChiave("same");first.setHashRichiesta("1".repeat(64));first.setStato("IN_CORSO");first.setCreataIl(Instant.now());idempotenza.saveAndFlush(first);
  var second=new OperazioneIdempotenteIva();second.setAmbito("RACE");second.setChiave("same");second.setHashRichiesta("1".repeat(64));second.setStato("IN_CORSO");second.setCreataIl(Instant.now());
  assertThrows(DataIntegrityViolationException.class,()->idempotenza.saveAndFlush(second));
 }
 @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
 void duePrimeRichiesteConcorrentiStessaChiaveCreanoUnSoloRecordH2() throws Exception {
  var barrier=new CyclicBarrier(2);var pool=Executors.newFixedThreadPool(2);
  try {
   java.util.concurrent.Callable<Boolean> insert=()->{
    try {
     return new TransactionTemplate(transactionManager).execute(status->{
      assertTrue(idempotenza.findByAmbitoAndChiave("RACE_CONCURRENT","same-key").isEmpty());
      try { barrier.await(5,TimeUnit.SECONDS); } catch(Exception e) { throw new IllegalStateException(e); }
      var e=new OperazioneIdempotenteIva();e.setAmbito("RACE_CONCURRENT");e.setChiave("same-key");e.setHashRichiesta("e".repeat(64));e.setStato("IN_CORSO");e.setCreataIl(Instant.now());
      idempotenza.saveAndFlush(e);return true;
     });
    } catch(DataIntegrityViolationException duplicate) { return false; }
   };
   var first=pool.submit(insert);var second=pool.submit(insert);
   boolean a=first.get(10,TimeUnit.SECONDS),b=second.get(10,TimeUnit.SECONDS);
   assertNotEquals(a,b,"Una sola delle due prime scritture concorrenti deve acquisire la chiave.");
   assertTrue(idempotenza.findByAmbitoAndChiave("RACE_CONCURRENT","same-key").isPresent());
  } finally { pool.shutdownNow(); }
 }
 @Test void allocazioneAccontoSommaImportiEImpedisceDoppioInserimentoCoppia(){var e=new RiconciliazioneAccontoIva();e.setRigaAccontoId(100L);e.setRigaFinaleId(200L);e.setVeicoloId(7L);e.setImponibileAllocato(new BigDecimal("50.00"));e.setImpostaAllocata(new BigDecimal("11.00"));e.setHashOperazione("b".repeat(64));e.setCreataDa("test");acconti.saveAndFlush(e);assertEquals(0,new BigDecimal("50.00").compareTo(acconti.sommaImponibileAcconto(100L)));var duplicate=new RiconciliazioneAccontoIva();duplicate.setRigaAccontoId(100L);duplicate.setRigaFinaleId(200L);duplicate.setVeicoloId(7L);duplicate.setImponibileAllocato(new BigDecimal("10.00"));duplicate.setImpostaAllocata(new BigDecimal("2.20"));duplicate.setHashOperazione("c".repeat(64));duplicate.setCreataDa("test");assertThrows(DataIntegrityViolationException.class,()->acconti.saveAndFlush(duplicate));}
 @Test void provaPagamentoPersistitaConHashEAudit(){var p=new ProvaPagamentoDocumento();p.setDocumentoId(501L);p.setDataPagamento(LocalDate.of(2026,12,20));p.setRiferimentoTransazione("TRX-501");p.setSha256Prova("d".repeat(64));p.setPercorsoProva("test/prova.pdf");p.setOperatore("test");var saved=prove.saveAndFlush(p);var loaded=prove.findAllByDocumentoIdOrderByDataPagamentoDescIdDesc(501L);assertEquals(1,loaded.size());assertEquals(saved.getId(),loaded.get(0).getId());assertEquals("d".repeat(64),loaded.get(0).getSha256Prova());}
}