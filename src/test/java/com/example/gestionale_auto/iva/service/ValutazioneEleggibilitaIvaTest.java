package com.example.gestionale_auto.iva.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ValutazioneEleggibilitaIvaTest {
    private static BigDecimal n(String value) { return new BigDecimal(value); }

    private ValutazioneEleggibilitaIva.Documento documento(
            boolean veicolo, boolean provenienza, boolean mancataDetrazione) {
        return new ValutazioneEleggibilitaIva.Documento(
            2, 2, true, "ACQUISTO", "TD01", false, false,
            veicolo, veicolo, provenienza, mancataDetrazione,
            provenienza && mancataDetrazione ? "Fascicolo acquisto #12" : "",
            false, false, false, true,
            List.of(new ValutazioneEleggibilitaIva.Riga(
                "N5", n("0"), n("10000"), n("0"), "I",
                false, false, 0, false, false, null)));
    }


    @Test
    void rigaIvaNullaBloccaSenzaGenerareEccezioneTecnica() {
        var input = new ValutazioneEleggibilitaIva.Documento(2, 2, true, "ACQUISTO", "TD01",
            false, false, false, false, false, false, "", false, false, false, true,
            java.util.Arrays.asList((ValutazioneEleggibilitaIva.Riga) null));
        var result = ValutazioneEleggibilitaIva.valuta(input);
        assertFalse(result.eleggibileMassiva());
        assertTrue(result.eccezioni().contains(ValutazioneEleggibilitaIva.Motivo.QUADRATURA));
    }

    @Test
    void n5ConVeicoloProvenienzaEProvaEleggibileMaNonValidaRegistrazione() {
        var result = ValutazioneEleggibilitaIva.valuta(documento(true, true, true));
        assertTrue(result.eleggibileMassiva());
        assertEquals("ELEGIBILE_N5_CON_PROVE", result.stato());
        assertEquals("REGIME_MARGINE", result.righe().get(0).trattamentoProposto());
        assertEquals("DETERMINISTICO_DOCUMENTALE", result.righe().get(0).certezza());
    }

    @Test
    void n5SenzaVeicoloEProvenienzaRestaEccezione() {
        var result = ValutazioneEleggibilitaIva.valuta(documento(false, false, false));
        assertFalse(result.eleggibileMassiva());
        assertTrue(result.eccezioni().contains(ValutazioneEleggibilitaIva.Motivo.VEICOLO));
        assertTrue(result.eccezioni().contains(ValutazioneEleggibilitaIva.Motivo.PROVENIENZA));
    }

    @Test
    void nonN5SenzaRegolaApprovataRestaEccezione() {
        var doc = documento(true, true, true);
        var row = new ValutazioneEleggibilitaIva.Riga("N4", n("0"), n("100"), n("0"),
            "I", false, false, 0, false, false, null);
        var input = new ValutazioneEleggibilitaIva.Documento(2, 2, true, "ACQUISTO", "TD01",
            false, false, true, true, true, true, "Fascicolo #1", false, false, false, true, List.of(row));
        var result = ValutazioneEleggibilitaIva.valuta(input);
        assertFalse(result.eleggibileMassiva());
        assertTrue(result.eccezioni().contains(ValutazioneEleggibilitaIva.Motivo.REGOLA_ASSENTE));
        assertTrue(result.eccezioni().contains(ValutazioneEleggibilitaIva.Motivo.DETRAIBILITA));
    }

    @Test
    void nonN5ConRegolaApprovataRestaComunqueRevisioneManuale() {
        var row = new ValutazioneEleggibilitaIva.Riga("N4", n("0"), n("100"), n("0"),
            "I", false, false, 1, true, true, "ESENTE");
        var input = new ValutazioneEleggibilitaIva.Documento(2, 2, true, "ACQUISTO", "TD01",
            false, false, false, false, false, false, "", false, false, false, true, List.of(row));
        var result = ValutazioneEleggibilitaIva.valuta(input);
        assertFalse(result.eleggibileMassiva());
        assertTrue(result.eccezioni().contains(ValutazioneEleggibilitaIva.Motivo.NON_N5_REVISIONE_MANUALE));
        assertEquals("ESENTE", result.righe().get(0).trattamentoProposto());
    }


    @Test
    void esportazioneN3NonEntraMaiNellaClassificazioneMassiva() {
        var row = new ValutazioneEleggibilitaIva.Riga("N3.1", n("0"), n("1000"), n("0"),
            "I", false, false, 1, true, true, "NON_IMPONIBILE");
        var input = new ValutazioneEleggibilitaIva.Documento(2, 2, true, "VENDITA", "TD01",
            false, false, true, true, true, true, "Prova export", false, false, false, true, List.of(row));
        var result = ValutazioneEleggibilitaIva.valuta(input);
        assertFalse(result.eleggibileMassiva());
        assertTrue(result.eccezioni().contains(ValutazioneEleggibilitaIva.Motivo.NATURA_NON_COHERENTE));
        assertTrue(result.eccezioni().contains(ValutazioneEleggibilitaIva.Motivo.NON_N5_REVISIONE_MANUALE));
    }

    @Test
    void conflittoRegoleNonEleggibile() {
        var row = new ValutazioneEleggibilitaIva.Riga("22", n("22"), n("100"), n("22"),
            "I", false, false, 2, true, true, "ORDINARIO");
        var input = new ValutazioneEleggibilitaIva.Documento(2, 2, true, "VENDITA", "TD01",
            false, false, false, false, false, false, "", false, false, false, true, List.of(row));
        assertTrue(ValutazioneEleggibilitaIva.valuta(input).eccezioni()
            .contains(ValutazioneEleggibilitaIva.Motivo.REGOLA_CONFLITTO));
    }

    @Test
    void reverseChargeNotePeriodoChiusoStaleEduplicatoBloccano() {
        var row = new ValutazioneEleggibilitaIva.Riga("N6.7", n("0"), n("100"), n("0"),
            "D", true, true, 0, false, false, null);
        var input = new ValutazioneEleggibilitaIva.Documento(1, 2, false, "ACQUISTO", "TD01",
            true, true, false, false, false, false, "", false, false, false, true, List.of(row));
        var result = ValutazioneEleggibilitaIva.valuta(input);
        assertFalse(result.eleggibileMassiva());
        assertTrue(result.eccezioni().containsAll(List.of(
            ValutazioneEleggibilitaIva.Motivo.SNAPSHOT_STALE,
            ValutazioneEleggibilitaIva.Motivo.QUADRATURA,
            ValutazioneEleggibilitaIva.Motivo.PERIODO_CHIUSO,
            ValutazioneEleggibilitaIva.Motivo.DUPLICATO,
            ValutazioneEleggibilitaIva.Motivo.REVERSE_CHARGE,
            ValutazioneEleggibilitaIva.Motivo.NOTE_CREDITO_DEBITO)));
    }

    @Test
    void accontoPermutaEdEsteroBloccano() {
        var row = new ValutazioneEleggibilitaIva.Riga("N5", n("0"), n("100"), n("0"),
            "I", false, false, 0, false, false, null);
        var input = new ValutazioneEleggibilitaIva.Documento(2, 2, true, "ACQUISTO", "TD01",
            false, false, true, true, true, true, "Prova", true, true, true, true, List.of(row));
        var result = ValutazioneEleggibilitaIva.valuta(input);
        assertFalse(result.eleggibileMassiva());
        assertTrue(result.eccezioni().containsAll(List.of(
            ValutazioneEleggibilitaIva.Motivo.PERMUTA,
            ValutazioneEleggibilitaIva.Motivo.ACCONTO,
            ValutazioneEleggibilitaIva.Motivo.UE_EXTRAUE)));
    }

    @Test
    void esigibilitaNonImmediataBloccaN5() {
        var row = new ValutazioneEleggibilitaIva.Riga("N5", n("0"), n("100"), n("0"),
            "D", false, false, 0, false, false, null);
        var input = new ValutazioneEleggibilitaIva.Documento(2, 2, true, "ACQUISTO", "TD01",
            false, false, true, true, true, true, "Prova", false, false, false, true, List.of(row));
        assertFalse(ValutazioneEleggibilitaIva.valuta(input).eleggibileMassiva());
    }

    @Test
    void n5RestaBloccatoSeMetodoMargineGlobaleNonConfermato() {
        var row = new ValutazioneEleggibilitaIva.Riga("N5", n("0"), n("100"), n("0"),
            "I", false, false, 0, false, false, null);
        var input = new ValutazioneEleggibilitaIva.Documento(2, 2, true, "ACQUISTO", "TD01",
            false, false, true, true, true, true, "Prova", false, false, false, false, List.of(row));
        var result = ValutazioneEleggibilitaIva.valuta(input);
        assertFalse(result.eleggibileMassiva());
        assertTrue(result.eccezioni().contains(ValutazioneEleggibilitaIva.Motivo.METODO_MARGINE_NON_CONFERMATO));
    }
}
