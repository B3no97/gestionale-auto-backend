package com.example.gestionale_auto.iva.model;
import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
class RegimeIvaVeicoloEvidenceTest {
 @Test void margineRichiedeTutteLeSeiEvidenze(){var e=new RegimeIvaVeicolo();assertFalse(e.proveMargineComplete());e.setIdentitaVeicoloVerificata(true);e.setProvenienzaVerificata(true);e.setMancataDetraibilitaDocumentata(true);e.setTipologiaCedente("PRIVATO");e.setRiferimentoProva("ATTO-1");assertFalse(e.proveMargineComplete());e.setAttestazione("Attestazione acquisita");assertTrue(e.proveMargineComplete());}
 @Test void campoProvaMancanteMantieneCandidaturaNonCompleta(){var e=new RegimeIvaVeicolo();e.setIdentitaVeicoloVerificata(true);e.setProvenienzaVerificata(true);e.setMancataDetraibilitaDocumentata(true);e.setTipologiaCedente("PRIVATO");e.setRiferimentoProva("ATTO-1");e.setAttestazione(" ");assertFalse(e.proveMargineComplete());}
}