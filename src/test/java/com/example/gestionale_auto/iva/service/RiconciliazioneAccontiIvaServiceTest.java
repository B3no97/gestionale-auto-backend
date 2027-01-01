package com.example.gestionale_auto.iva.service;
import org.junit.jupiter.api.Test; import org.springframework.web.server.ResponseStatusException; import java.math.BigDecimal; import static org.junit.jupiter.api.Assertions.*;
class RiconciliazioneAccontiIvaServiceTest {
 @Test void bloccaDoppioConteggioQuandoAllocazioniSuperanoCapienzaAcconto(){
  var error=assertThrows(ResponseStatusException.class,()->RiconciliazioneAccontiIvaService.verificaCapienza(new BigDecimal("100.00"),new BigDecimal("22.00"),new BigDecimal("80.00"),new BigDecimal("17.60"),new BigDecimal("25.00"),new BigDecimal("5.50")));
  assertEquals(409,error.getStatusCode().value());
 }
 @Test void consenteAllocazioneCheEsaurisceEsattamenteCapienzaAcconto(){
  assertDoesNotThrow(()->RiconciliazioneAccontiIvaService.verificaCapienza(new BigDecimal("100.00"),new BigDecimal("22.00"),new BigDecimal("80.00"),new BigDecimal("17.60"),new BigDecimal("20.00"),new BigDecimal("4.40")));
 }
}