package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.model.*;
import com.example.gestionale_auto.amministrazione.repository.*;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.iva.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ArchiviazioneDocumentiServiceTest {
 private ArchiviazioneDocumentiService service(DocumentoAmministrativoRepository docs,
     ImportazioneDocumentaleRepository queue, RegistrazioneIvaRepository iva,
     OperazioneMargineIvaRepository margin, PrimaNotaRepository pn,
     AllegatoAmministrativoRepository attachments, PlatformTransactionManager tx) {
  return new ArchiviazioneDocumentiService(docs,queue,iva,margin,pn,attachments,new ObjectMapper(),tx);
 }
 private PlatformTransactionManager tx() {
  PlatformTransactionManager tx=mock(PlatformTransactionManager.class);
  when(tx.getTransaction(any(TransactionDefinition.class))).thenReturn(mock(TransactionStatus.class));
  return tx;
 }
 private DocumentoAmministrativo doc(long id,String stato) {
  DocumentoAmministrativo d=new DocumentoAmministrativo(); d.setId(id);
  d.setStato(DocumentoAmministrativo.Stato.valueOf(stato)); d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
  d.setNumeroDocumento("ZIP-"+id); d.setDataDocumento(LocalDate.of(2026,6,1));
  d.setTotale(new BigDecimal("122.00")); d.setValuta("EUR"); d.setModificatoIl(Instant.parse("2026-06-02T00:00:00Z"));
  d.setDatiEstratti("{\"importazioneCodaId\":"+id+"}");
  return d;
 }
 private ImportazioneDocumentale q(long id,long documentoId) {
  ImportazioneDocumentale q=new ImportazioneDocumentale(); q.setId(id); q.setDocumentoId(documentoId);
  q.setSha256("sha-"+id); q.setStato(ImportazioneDocumentale.Stato.REGISTRATA); return q;
 }

 @Test void previewSelezioneEsatta50NonIncludeTrePreesistentiNeTestArchiviato() {
  var docs=mock(DocumentoAmministrativoRepository.class); var queue=mock(ImportazioneDocumentaleRepository.class);
  var iva=mock(RegistrazioneIvaRepository.class); var margin=mock(OperazioneMargineIvaRepository.class);
  var pn=mock(PrimaNotaRepository.class); var attachments=mock(AllegatoAmministrativoRepository.class);
  Map<Long,DocumentoAmministrativo> map=new HashMap<>();
  for(long id=4;id<=53;id++) { var d=doc(id,"REGISTRATO"); map.put(id,d); when(docs.findById(id)).thenReturn(Optional.of(d)); when(queue.findAllByDocumentoId(id)).thenReturn(List.of(q(id,id))); }
  for(long id=1;id<=3;id++) { var d=doc(id,"REGISTRATO"); map.put(id,d); when(docs.findById(id)).thenReturn(Optional.of(d)); when(queue.findAllByDocumentoId(id)).thenReturn(List.of()); }
  var test=doc(54,"ARCHIVIATO"); when(docs.findById(54L)).thenReturn(Optional.of(test)); when(queue.findAllByDocumentoId(54L)).thenReturn(List.of());
  when(iva.existsByDocumentoIdAndStatoNot(anyLong(),any())).thenReturn(false);
  when(margin.existsByDocumentoIdAndStatoNot(anyLong(),any())).thenReturn(false);
  when(pn.existsByDocumentoId(anyLong())).thenReturn(false);
  when(attachments.findAllByDocumentoIdOrderByCaricatoIlDesc(anyLong())).thenReturn(List.of());
  var svc=service(docs,queue,iva,margin,pn,attachments,tx());
  var result=svc.anteprima(java.util.stream.LongStream.rangeClosed(4,53).boxed().toList());
  assertEquals(50,result.get("documentiRichiesti"));
  assertEquals(50L,((Number)result.get("archiviabili")).longValue());
  assertEquals(50,((List<?>)result.get("elementi")).size());
  assertEquals(0,result.get("bloccati"));
  assertEquals(50,((Number)result.get("conCodaImportazione")).intValue());
  verify(docs,never()).findById(1L); verify(docs,never()).findById(54L);
 }

 @Test void bloccaPreesistentiECollegamentiFiscaliContabili() {
  var docs=mock(DocumentoAmministrativoRepository.class); var queue=mock(ImportazioneDocumentaleRepository.class);
  var iva=mock(RegistrazioneIvaRepository.class); var margin=mock(OperazioneMargineIvaRepository.class);
  var pn=mock(PrimaNotaRepository.class); var attachments=mock(AllegatoAmministrativoRepository.class);
  var d=doc(10,"REGISTRATO"); when(docs.findById(10L)).thenReturn(Optional.of(d));
  when(queue.findAllByDocumentoId(10L)).thenReturn(List.of());
  when(iva.existsByDocumentoIdAndStatoNot(10L,com.example.gestionale_auto.iva.model.StatoRegistrazioneIva.STORNATA)).thenReturn(true);
  when(margin.existsByDocumentoIdAndStatoNot(anyLong(),any())).thenReturn(false);
  when(pn.existsByDocumentoId(anyLong())).thenReturn(false);
  when(attachments.findAllByDocumentoIdOrderByCaricatoIlDesc(10L)).thenReturn(List.of());
  var svc=service(docs,queue,iva,margin,pn,attachments,tx());
  var row=(Map<?,?>)((List<?>)svc.anteprima(List.of(10L)).get("elementi")).get(0);
  assertEquals("BLOCCATO",row.get("esito"));
  assertTrue(((List<?>)row.get("blocchi")).toString().contains("coda di importazione"));
  assertTrue(((List<?>)row.get("blocchi")).toString().contains("Registrazione IVA"));
 }

 @Test void rifiutaPreviewStalePrimaDiQualsiasiScrittura() {
  var docs=mock(DocumentoAmministrativoRepository.class); var queue=mock(ImportazioneDocumentaleRepository.class);
  var iva=mock(RegistrazioneIvaRepository.class); var margin=mock(OperazioneMargineIvaRepository.class);
  var pn=mock(PrimaNotaRepository.class); var attachments=mock(AllegatoAmministrativoRepository.class);
  var d=doc(10,"REGISTRATO"); when(docs.findById(10L)).thenReturn(Optional.of(d));
  when(queue.findAllByDocumentoId(10L)).thenReturn(List.of(q(1,10)));
  when(iva.existsByDocumentoIdAndStatoNot(anyLong(),any())).thenReturn(false);
  when(margin.existsByDocumentoIdAndStatoNot(anyLong(),any())).thenReturn(false);
  when(pn.existsByDocumentoId(anyLong())).thenReturn(false);
  when(attachments.findAllByDocumentoIdOrderByCaricatoIlDesc(anyLong())).thenReturn(List.of());
  var svc=service(docs,queue,iva,margin,pn,attachments,tx());
  String token=(String)svc.anteprima(List.of(10L)).get("tokenAnteprima");
  d.setModificatoIl(Instant.parse("2026-06-03T00:00:00Z"));
  assertThrows(ResponseStatusException.class,()->svc.archivia(new com.example.gestionale_auto.amministrazione.dto.ArchiviazioneDocumentiRequest(List.of(10L),token,"Rimozione batch ZIP autorizzata")));
  verify(docs,never()).findByIdForUpdate(anyLong());
 }
}
