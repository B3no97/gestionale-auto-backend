package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.model.*;
import com.example.gestionale_auto.amministrazione.repository.*;
import com.example.gestionale_auto.service.R2StorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ImportazioneZipOrphanAuditServiceTest {
 @Test void dryRunR2RegistraCandidatiSenzaInvocareDelete(){
  var scans=mock(ImportazioneZipOrphanScanRepository.class);
  var importazioni=mock(ImportazioneDocumentaleRepository.class);
  var allegati=mock(AllegatoAmministrativoRepository.class);
  var prove=mock(com.example.gestionale_auto.iva.repository.ProvaPagamentoDocumentoRepository.class);
  @SuppressWarnings("unchecked") var provider=(ObjectProvider<R2StorageService>)mock(ObjectProvider.class);
  var r2=mock(R2StorageService.class);
  when(provider.getIfAvailable()).thenReturn(r2);
  when(r2.listPrivateDocumentKeys()).thenReturn(List.of("amministrazione/keep/a.pdf","amministrazione/orphan/b.pdf"));
  var imp=new ImportazioneDocumentale();imp.setPercorsoStorage("r2:amministrazione/keep/a.pdf");
  when(importazioni.findAll()).thenReturn(List.of(imp));
  var attachment=new AllegatoAmministrativo();attachment.setPercorsoStorage("r2:amministrazione/keep/attachment.pdf");
  when(allegati.findAll()).thenReturn(List.of(attachment));
  var proof=new com.example.gestionale_auto.iva.model.ProvaPagamentoDocumento();proof.setPercorsoProva("r2:amministrazione/keep/payment.pdf");
  when(prove.findAll()).thenReturn(List.of(proof));
  when(scans.saveAndFlush(any())).thenAnswer(i->i.getArgument(0));
  var service=new ImportazioneZipOrphanAuditService(scans,importazioni,allegati,prove,new ObjectMapper(),provider);
  var result=service.dryRunStorage();
  assertEquals(2,result.oggettiScansionati());
  assertEquals(2,result.riferimentiDb());
  assertEquals(1,result.candidatiOrfani());
  assertEquals(List.of("r2:amministrazione/orphan/b.pdf"),result.percorsiCandidati());
  assertFalse(result.cancellazioniEseguite());
  verify(r2,never()).deletePrivateDocument(anyString());
  verify(r2,never()).deletePublicImage(anyString());
 }
}
