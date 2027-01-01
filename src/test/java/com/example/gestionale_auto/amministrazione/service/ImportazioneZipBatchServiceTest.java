package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.model.*;
import com.example.gestionale_auto.amministrazione.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.multipart.MultipartFile;
import java.time.Instant;
import java.util.Optional;
import java.util.function.Consumer;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ImportazioneZipBatchServiceTest {
 @Test void leaseScadutoVieneRiacquisitoEEntryCompletataNonVieneDuplicata() throws Exception {
  var batches=mock(ImportazioneZipBatchRepository.class);var entries=mock(ImportazioneZipBatchVoceRepository.class);
  var zip=mock(ImportazioneZipService.class);var coda=mock(CodaImportazioniService.class);
  var txManager=mock(PlatformTransactionManager.class);
  when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
  var batch=new ImportazioneZipBatch();batch.setId(9L);batch.setHashArchivio("a".repeat(64));batch.setNomeOriginale("resume.zip");
  batch.setDimensioneBytes(4);batch.setPercorsoArchivio("reupload-required:"+"a".repeat(64));batch.setStato("INTERROTTO");
  batch.setCreatoDa("test");batch.setLeaseToken("expired-token");batch.setLeaseScadeIl(Instant.now().minusSeconds(30));
  batch.setTotaleVoci(1);batch.setVociCompletate(1);
  when(batches.findByHashArchivio("a".repeat(64))).thenReturn(Optional.of(batch));
  when(batches.findByIdForUpdate(9L)).thenReturn(Optional.of(batch));
  when(batches.saveAndFlush(any())).thenAnswer(i->i.getArgument(0));
  when(batches.save(any())).thenAnswer(i->i.getArgument(0));
  var completed=new ImportazioneZipBatchVoce();completed.setBatch(batch);completed.setPercorsoEntry("fatture/a.xml");
  completed.setNomeOriginale("a.xml");completed.setStato("COMPLETATA");completed.setTentativi(1);
  when(entries.findByBatchIdAndPercorsoEntry(9L,"fatture/a.xml")).thenReturn(Optional.of(completed));
  var archive=new MockMultipartFile("file","resume.zip","application/zip",new byte[]{1,2,3,4});
  doAnswer(inv->{Consumer<ImportazioneZipService.VoceZip> callback=inv.getArgument(1);
   callback.accept(new ImportazioneZipService.VoceZip("a.xml","fatture/a.xml",null,null,"synthetic parse error"));
   return new ImportazioneZipService.Statistiche(1,1,0,0,1,0,0);
  }).when(zip).processa(any(MultipartFile.class),any());
  var service=new ImportazioneZipBatchService(batches,entries,zip,coda,txManager);
  var result=service.processa(archive);
  assertEquals(9L,result.batchId());assertEquals("COMPLETATO",result.stato());
  assertEquals(1,result.completate());verify(coda,never()).acquisisciZipEntry(any(),anyString());
  verify(entries,never()).saveAndFlush(any());
  assertNull(batch.getLeaseToken());assertNull(batch.getLeaseScadeIl());
 }
}
