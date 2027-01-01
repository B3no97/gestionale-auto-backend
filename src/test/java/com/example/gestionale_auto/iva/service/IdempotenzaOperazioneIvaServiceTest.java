package com.example.gestionale_auto.iva.service;
import com.example.gestionale_auto.iva.model.OperazioneIdempotenteIva;
import com.example.gestionale_auto.iva.repository.OperazioneIdempotenteIvaRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.dao.DataIntegrityViolationException;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
class IdempotenzaOperazioneIvaServiceTest {
 @Test void retryRestituisceRispostaPersistitaSenzaRipetereOperazione() throws Exception {
  var repository=mock(OperazioneIdempotenteIvaRepository.class); var mapper=new ObjectMapper();
  var service=new IdempotenzaOperazioneIvaService(repository,mapper); var payload=Map.of("documentoId",42,"decisione","CONFERMA");
  var expected=Map.of("id",42,"stato","OK"); var record=new OperazioneIdempotenteIva();
  record.setHashRichiesta(sha(mapper,payload)); record.setStato("COMPLETATA"); record.setTipoRisposta(Map.class.getName());
  record.setRispostaJson(mapper.writeValueAsString(expected));
  when(repository.findByAmbitoAndChiave("CONFERMA_SINGOLA","req-42")).thenReturn(Optional.empty(),Optional.of(record));
  AtomicInteger calls=new AtomicInteger();
  assertEquals(expected,service.esegui("CONFERMA_SINGOLA","req-42",payload,Map.class,()->{calls.incrementAndGet();return expected;}));
  assertEquals(expected,service.esegui("CONFERMA_SINGOLA","req-42",payload,Map.class,()->{calls.incrementAndGet();return Map.of("id",99);}));
  assertEquals(1,calls.get()); verify(repository).saveAndFlush(any(OperazioneIdempotenteIva.class));
 }
 @Test void payloadDifferenteConStessaChiaveEConflitto() {
  var repository=mock(OperazioneIdempotenteIvaRepository.class); var mapper=new ObjectMapper();
  var service=new IdempotenzaOperazioneIvaService(repository,mapper); var record=new OperazioneIdempotenteIva();
  record.setHashRichiesta(sha(mapper,Map.of("importo",10))); record.setStato("COMPLETATA");
  record.setTipoRisposta(Map.class.getName()); record.setRispostaJson("{}");
  when(repository.findByAmbitoAndChiave("F24","key-1")).thenReturn(Optional.of(record));
  var error=assertThrows(ResponseStatusException.class,()->service.esegui("F24","key-1",Map.of("importo",11),Map.class,()->Map.of()));
  assertEquals(409,error.getStatusCode().value()); verify(repository,never()).saveAndFlush(any());
 }
 @Test void collisioneConcorrenzialeSullaChiaveRestituisceConflittoControllato() {
  var repository=mock(OperazioneIdempotenteIvaRepository.class); var service=new IdempotenzaOperazioneIvaService(repository,new ObjectMapper());
  when(repository.findByAmbitoAndChiave("ACCONTO","same-key")).thenReturn(Optional.empty());
  when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate key"));
  var error=assertThrows(ResponseStatusException.class,()->service.esegui("ACCONTO","same-key",Map.of("riga",1),Map.class,Map::of));
  assertEquals(409,error.getStatusCode().value());
 }
 private static String sha(ObjectMapper mapper,Object value) {
  try { return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(mapper.writeValueAsBytes(value))); }
  catch(Exception e){throw new IllegalStateException(e);}
 }
}