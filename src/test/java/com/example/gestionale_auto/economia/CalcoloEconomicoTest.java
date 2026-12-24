package com.example.gestionale_auto.economia;

import com.example.gestionale_auto.economia.Modello.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CalcoloEconomicoTest {
    private static final LocalDate OGGI = LocalDate.of(2026, 12, 24);

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static void uguale(String atteso, BigDecimal v) {
        assertNotNull(v);
        assertEquals(0, d(atteso).compareTo(v), "atteso " + atteso + ", trovato " + v);
    }

    private static Veicolo auto(long id, String stato) {
        return new Veicolo(id, "AB00" + id + "CD", "M", "X", stato, LocalDate.of(2026, 1, 10));
    }

    private static Voce costo(long auto, String categoria, String importo) {
        return new Voce(null, auto, true, categoria, LocalDate.of(2026, 1, 10), d(importo));
    }

    private static Voce ricavo(long auto, String categoria, String importo) {
        return new Voce(null, auto, false, categoria, LocalDate.of(2026, 12, 1), d(importo));
    }

    private static Riepilogo calcola(List<Veicolo> a, Voce... voci) {
        return CalcoloEconomico.calcola(a, List.of(voci), List.of(), OGGI);
    }

    @Test
    void acquistatoNonVenduto() {
        Riepilogo r = CalcoloEconomico.calcola(List.of(auto(1, "Disponibile")),
                List.of(costo(1, "Acquisto", "10000")), List.of(new Annuncio(1L, d("12500"), true)), OGGI);
        uguale("10000", r.totali().capitaleImmobilizzato());
        uguale("2500", r.totali().margineAtteso());
        uguale("20", r.veicoli().get(0).marginalitaAttesa());
        assertNull(r.veicoli().get(0).margineRealizzato());
    }

    @Test
    void vendutoConCostiAccessori() {
        Riepilogo r = calcola(List.of(auto(1, "Venduta")), costo(1, "Acquisto", "10000.10"),
                costo(1, "Revisione", "200.20"), ricavo(1, "Vendita", "12000"), ricavo(1, "Altro", "50"));
        VeicoloEconomia v = r.veicoli().get(0);
        uguale("10200.30", v.costoTotale());
        uguale("1799.70", v.margineRealizzato());
        uguale("15.00", v.marginalita());
        uguale("17.64", v.roi());
        uguale("0", r.totali().capitaleImmobilizzato());
        uguale("1799.70", r.mesi().get("2026-12").margine());
    }

    @Test
    void vendutoSenzaAccessoriEPermutaContaNelMese() {
        Riepilogo r = calcola(List.of(auto(1, "Venduta")), costo(1, "Acquisto", "8000"),
                ricavo(1, "Vendita con Permuta", "10000"));
        uguale("2000", r.mesi().get("2026-12").margine());
        uguale("2000", r.trimestri().get("2026-Q4").margine());
    }

    @Test
    void datiIncompletiNonProduconoMargine() {
        Riepilogo r = calcola(List.of(auto(1, "Venduta"), auto(2, "Venduta")), ricavo(1, "Vendita", "9000"));
        assertNull(r.veicoli().get(0).margineRealizzato());
        assertEquals(1, r.anni().get("2026").venditeSenzaMargine());
        uguale("0", r.anni().get("2026").margine());
        assertNull(r.anni().get("2026").marginalita());
        assertTrue(r.anomalie().stream().anyMatch(a -> a.codice().equals("VENDITA_MANCANTE")));
        assertEquals(0, r.totali().veicoliInStock());
    }

    @Test
    void prezzoZero() {
        VeicoloEconomia v = calcola(List.of(auto(1, "Venduta")), costo(1, "Acquisto", "1000"),
                ricavo(1, "Vendita", "0")).veicoli().get(0);
        uguale("-1000", v.margineRealizzato());
        assertNull(v.marginalita());
        uguale("-100", v.roi());
    }

    @Test
    void archiviatoCioeEliminatoNonEntraNeiTotali() {
        Riepilogo r = calcola(List.of(), costo(9, "Acquisto", "5000"));
        uguale("0", r.totali().capitaleImmobilizzato());
        assertEquals("MOVIMENTI_ORFANI", r.anomalie().get(0).codice());
    }

    @Test
    void venditaRegistrataConStatoDisponibileNonEStock() {
        Riepilogo r = calcola(List.of(auto(1, "Disponibile")), costo(1, "Acquisto", "1000"), ricavo(1, "Vendita", "1500"));
        assertEquals(0, r.totali().veicoliInStock());
        uguale("500", r.totali().realizzato().margine());
    }

    @Test
    void aggregatiUgualiAllaSommaDeiSingoli() {
        List<Veicolo> a = new ArrayList<>(List.of(auto(1, "Venduta"), auto(2, "Venduta"), auto(3, "Disponibile"),
                auto(4, "Disponibile")));
        Riepilogo r = calcola(a, costo(1, "Acquisto", "0.10"), ricavo(1, "Vendita", "0.30"),
                costo(2, "Acquisto", "100"), ricavo(2, "Vendita", "90"),
                costo(3, "Acquisto", "0.10"), costo(3, "Benzina", "0.20"), costo(4, "acquisto ", "1000"));
        uguale("-9.80", r.totali().realizzato().margine());
        uguale("-9.80", r.veicoli().stream().map(VeicoloEconomia::margineRealizzato)
                .filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add));
        uguale("1000.30", r.totali().capitaleImmobilizzato());
    }

    @Test
    void simulazioneNonRaddoppiaLAcquisto() {
        Simulazione s = CalcoloEconomico.simula(List.of(costo(1, "Acquisto", "1000"), costo(1, "Benzina", "50")),
                d("999"), d("50"), d("1500"));
        uguale("1100", s.costoTotale());
        uguale("400", s.margineLordo());
    }
}
