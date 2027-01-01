package com.example.gestionale_auto.iva.model;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
class RegimeIvaVeicoloEvidenceTest {
 @Test void margineRichiedeTutteLeSeiEvidenze(){var e=new RegimeIvaVeicolo();assertFalse(e.proveMargineComplete());e.setIdentitaVeicoloVerificata(true);e.setProvenienzaVerificata(true);e.setMancataDetraibilitaDocumentata(true);e.setTipologiaCedente("PRIVATO");e.setRiferimentoProva("ATTO-1");assertFalse(e.proveMargineComplete());e.setAttestazione("Attestazione acquisita");assertTrue(e.proveMargineComplete());}
 @Test void campoProvaMancanteMantieneCandidaturaNonCompleta(){var e=new RegimeIvaVeicolo();e.setIdentitaVeicoloVerificata(true);e.setProvenienzaVerificata(true);e.setMancataDetraibilitaDocumentata(true);e.setTipologiaCedente("PRIVATO");e.setRiferimentoProva("ATTO-1");e.setAttestazione(" ");assertFalse(e.proveMargineComplete());}
 @Test void evidenzeMargineCoerentiPerPrivatoConsentonoValidazioneEsplicita(){
  var e=new RegimeIvaVeicolo();e.setTrattamento(TrattamentoIva.REGIME_MARGINE);e.setProvenienzaAcquisto(ProvenienzaAcquisto.PRIVATO);
  e.setIdentitaVeicoloVerificata(true);e.setProvenienzaVerificata(true);e.setMancataDetraibilitaDocumentata(true);
  e.setTipologiaCedente("PRIVATO");e.setRiferimentoProva("ATTO-1");e.setAttestazione("Attestazione acquisto da privato");
  assertTrue(e.proveMargineCoerenti());
 }
 @Test void evidenzeContraddittorieCedenteProvenienzaFallisconoChiuse(){
  var e=new RegimeIvaVeicolo();e.setTrattamento(TrattamentoIva.REGIME_MARGINE);e.setProvenienzaAcquisto(ProvenienzaAcquisto.PRIVATO);
  e.setIdentitaVeicoloVerificata(true);e.setProvenienzaVerificata(true);e.setMancataDetraibilitaDocumentata(true);
  e.setTipologiaCedente("RIVENDITORE REGIME MARGINE");e.setRiferimentoProva("ATTO-1");e.setAttestazione("Attestazione acquisto da privato");
  assertFalse(e.proveMargineCoerenti());
 }
 @Test void attestazioneNonCoerenteConProvenienzaRestaNonValidabile(){
  var e=new RegimeIvaVeicolo();e.setTrattamento(TrattamentoIva.REGIME_MARGINE);e.setProvenienzaAcquisto(ProvenienzaAcquisto.FRANCHIGIA_UE);
  e.setIdentitaVeicoloVerificata(true);e.setProvenienzaVerificata(true);e.setMancataDetraibilitaDocumentata(true);
  e.setTipologiaCedente("FRANCHIGIA UE");e.setRiferimentoProva("ATTO-UE");e.setAttestazione("Attestazione acquisto da privato");
  assertFalse(e.proveMargineCoerenti());
 }
 @Test void accettaAttestazioneItalianaCoerenteConProvenienzaRegimeMargine(){
  var e=new RegimeIvaVeicolo();e.setTrattamento(TrattamentoIva.REGIME_MARGINE);e.setProvenienzaAcquisto(ProvenienzaAcquisto.REGIME_MARGINE);
  e.setIdentitaVeicoloVerificata(true);e.setProvenienzaVerificata(true);e.setMancataDetraibilitaDocumentata(true);
  e.setTipologiaCedente("RIVENDITORE REGIME MARGINE");e.setRiferimentoProva("ATTO-2");e.setAttestazione("Attestazione acquisto in regime del margine");
  assertTrue(e.proveMargineCoerenti());
 }
 @Test void provenienzaAssenteRestaFailClosed(){
  var e=new RegimeIvaVeicolo();e.setTrattamento(TrattamentoIva.REGIME_MARGINE);
  e.setIdentitaVeicoloVerificata(true);e.setProvenienzaVerificata(true);e.setMancataDetraibilitaDocumentata(true);
  e.setTipologiaCedente("PRIVATO");e.setRiferimentoProva("ATTO");e.setAttestazione("Attestazione acquisto da privato");
  assertFalse(e.proveMargineCoerenti());
 }
}