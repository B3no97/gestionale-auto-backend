package com.example.gestionale_auto.iva.controller;

import com.example.gestionale_auto.iva.dto.ProvaPagamentoDocumentoResponse;
import com.example.gestionale_auto.iva.model.OperazioneIdempotenteIva;
import com.example.gestionale_auto.iva.repository.OperazioneIdempotenteIvaRepository;
import com.example.gestionale_auto.iva.service.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AccontiIvaControllerIdempotencyTest {
 @Test void retryUploadProvaPagamentoRestituisceRispostaPersistitaEConflittoSuFileDiverso() throws Exception {
  var repo=mock(OperazioneIdempotenteIvaRepository.class);
  Map<String,OperazioneIdempotenteIva> records=new HashMap<>();
  when(repo.findByAmbitoAndChiave(anyString(),anyString())).thenAnswer(i->Optional.ofNullable(records.get(i.getArgument(0)+"|"+i.getArgument(1))));
  when(repo.saveAndFlush(any())).thenAnswer(i->{var r=(OperazioneIdempotenteIva)i.getArgument(0);records.put(r.getAmbito()+"|"+r.getChiave(),r);return r;});
  when(repo.save(any())).thenAnswer(i->{var r=(OperazioneIdempotenteIva)i.getArgument(0);records.put(r.getAmbito()+"|"+r.getChiave(),r);return r;});
  var proofService=mock(ProvaPagamentoDocumentoService.class);
  var expected=new ProvaPagamentoDocumentoResponse(5L,88L,LocalDate.of(2026,12,30),"TRX-1","a".repeat(64),"operatore",java.time.Instant.parse("2026-12-30T12:00:00Z"));
  when(proofService.registra(eq(88L),eq(LocalDate.of(2026,12,30)),eq("TRX-1"),any())).thenReturn(expected);
  var controller=new AccontiIvaController(mock(RiconciliazioneAccontiIvaService.class),proofService,
      new IdempotenzaOperazioneIvaService(repo,new ObjectMapper().findAndRegisterModules()));
  var file=new MockMultipartFile("file","proof.pdf","application/pdf",new byte[]{1,2,3});
  var first=controller.registraProva(88L,LocalDate.of(2026,12,30),"TRX-1",file,"proof-key");
  var retry=controller.registraProva(88L,LocalDate.of(2026,12,30),"TRX-1",file,"proof-key");
  assertEquals(expected,first);assertEquals(expected,retry);
  var different=new MockMultipartFile("file","proof.pdf","application/pdf",new byte[]{1,2,4});
  var conflict=assertThrows(ResponseStatusException.class,
      ()->controller.registraProva(88L,LocalDate.of(2026,12,30),"TRX-1",different,"proof-key"));
  assertEquals(409,conflict.getStatusCode().value());
  verify(proofService,times(1)).registra(eq(88L),eq(LocalDate.of(2026,12,30)),eq("TRX-1"),any());
 }
}
