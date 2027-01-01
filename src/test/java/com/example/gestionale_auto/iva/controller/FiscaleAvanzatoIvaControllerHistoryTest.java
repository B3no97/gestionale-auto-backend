package com.example.gestionale_auto.iva.controller;

import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.*;
import com.example.gestionale_auto.iva.service.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal; import java.time.*; import java.util.List;
import static org.junit.jupiter.api.Assertions.*; import static org.mockito.Mockito.*;

class FiscaleAvanzatoIvaControllerHistoryTest {
 @Test void getStoriciRestituisconoRettificheDifferimentiEPropostePersistite(){
  var liquidazioniService=mock(LiquidazionePeriodicaIvaService.class);
  var annualService=mock(GestioneF24AnnualeService.class);
  var movimentiService=mock(MovimentoF24Service.class);
  var idempotenza=mock(IdempotenzaOperazioneIvaService.class);
  var rettifiche=mock(LiquidazioneRettificaIvaRepository.class);
  var differimenti=mock(IvaDifferimentoTrimestraleRepository.class);
  var trimestrali=mock(PropostaF24IvaRepository.class);
  var annuali=mock(PropostaF24AnnualeIvaRepository.class);
  var controller=new FiscaleAvanzatoIvaController(liquidazioniService,annualService,movimentiService,idempotenza,
      rettifiche,differimenti,trimestrali,annuali,new ObjectMapper());
  var liquidation=new LiquidazionePeriodicaIva();liquidation.setId(12L);
  var correction=new LiquidazioneRettificaIva();correction.setId(4L);correction.setLiquidazione(liquidation);
  correction.setVersione(2);correction.setPeriodoDal(LocalDate.of(2026,1,1));correction.setPeriodoAl(LocalDate.of(2026,3,31));
  correction.setCreditoPrecedente(BigDecimal.ZERO);correction.setSaldo(new BigDecimal("120.00"));
  correction.setImportoDaVersare(new BigDecimal("120.00"));correction.setCreditoDaRiportare(BigDecimal.ZERO);
  correction.setHashSnapshot("a".repeat(64));correction.setMotivo("test");correction.setCreataDa("operatore");
  when(rettifiche.findAllByLiquidazioneIdOrderByVersioneAsc(12L)).thenReturn(List.of(correction));
  assertEquals(2,controller.elencoRettifiche(12L).get(0).versione());

  var deferral=new IvaDifferimentoTrimestrale();deferral.setId(5L);deferral.setLiquidazione(liquidation);
  deferral.setAnno(2026);deferral.setTrimestre(1);deferral.setImportoPeriodo(new BigDecimal("120.00"));
  deferral.setImportoRiportato(BigDecimal.ZERO);deferral.setImportoAggregato(new BigDecimal("120.00"));
  deferral.setImportoDaVersare(new BigDecimal("121.20"));deferral.setStato("DIFFERITO");
  deferral.setLiquidazioniOrigineJson("[12]");deferral.setHashSnapshot("b".repeat(64));deferral.setCreatoIl(Instant.now());
  when(differimenti.findAllByOrderByAnnoDescTrimestreDesc()).thenReturn(List.of(deferral));
  assertEquals(List.of(12L),controller.elencoDifferimenti().get(0).liquidazioniOrigine());

  var quarterly=new PropostaF24Iva();quarterly.setId(6L);quarterly.setLiquidazione(liquidation);quarterly.setCodiceTributo("6031");
  quarterly.setAnnoRiferimento(2026);quarterly.setImpostaBase(new BigDecimal("120.00"));quarterly.setInteressi(new BigDecimal("1.20"));
  quarterly.setImportoTotale(new BigDecimal("121.20"));quarterly.setHashLiquidazione("c".repeat(64));
  quarterly.setCreataIl(Instant.now());quarterly.setScadenza(LocalDate.of(2026,5,18));quarterly.setAcconto6035Applicato(BigDecimal.ZERO);
  when(trimestrali.findAllByLiquidazioneIdOrderByCreataIlDesc(12L)).thenReturn(List.of(quarterly));
  assertEquals("6031",controller.elencoProposteTrimestrali(12L).get(0).codiceTributo());

  var annual=new PropostaF24AnnualeIva();annual.setId(7L);annual.setAnnoRiferimento(2026);annual.setCodiceTributo("6099");
  annual.setMetodoCalcolo("DICHIARAZIONE");annual.setBaseCalcolo(new BigDecimal("300.00"));
  annual.setPercentualeCalcolo(new BigDecimal("100.00"));annual.setImportoProposto(new BigDecimal("300.00"));
  annual.setImportoGiaVersato(BigDecimal.ZERO);annual.setRiferimentoProva("dichiarazione");annual.setHashProva("d".repeat(64));
  annual.setScadenza(LocalDate.of(2027,3,16));annual.setCreataIl(Instant.now());
  when(annuali.findAllByAnnoRiferimentoOrderByCreataIlDesc(2026)).thenReturn(List.of(annual));
  assertEquals("6099",controller.elencoProposteAnnuali(2026).get(0).codiceTributo());
 }
}
