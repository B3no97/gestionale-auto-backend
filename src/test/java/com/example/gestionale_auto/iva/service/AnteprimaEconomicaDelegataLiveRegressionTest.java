package com.example.gestionale_auto.iva.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class AnteprimaEconomicaDelegataLiveRegressionTest {
    private static final String PIVA_ANONIMA = "IT00000000000";

    @Test void fixtureAnonimizzataRiproduceAtteso50Documenti66RigheEImportiRiconciliati() {
        List<AnteprimaEconomicaDelegata.Riga> rows = new ArrayList<>();
        long id = 1;

        id = addGross(rows, id, 9, "RIPARAZIONI", "Ricambio filtro olio", null,
            "3466.56", "625.12");
        // Il primo riepilogo pratica è N1 neutro; il residuo resta eccezione per ruolo non identificato.
        id = addPracticeRows(rows, id);
        id = addGross(rows, id, 5, "CARBURANTE", "Gasolio autotrazione", null,
            "625.18", "112.75");
        id = addGross(rows, id, 5, "STAMPANTE", "Toner stampante", null,
            "795.42", "206.25");
        id = addGross(rows, id, 5, "COMMERCIALISTA", "Tenuta contabilità", null,
            "795.42", "206.25");
        id = addGross(rows, id, 5, "LAVAGGI_CARD", "Card lavaggio auto", null,
            "795.42", "78.66");
        id = addGross(rows, id, 5, "PASTO", "Pranzo ristorante", null,
            "795.42", "78.67");

        // Due documenti N5 con nove righe economiche ciascuno completano 50 documenti e 66 righe.
        for (int d = 0; d < 2; d++) {
            long documentId = id++;
            for (int line = 0; line < 9; line++) {
                rows.add(riga(documentId, "VEICOLO_N5", "Acquisto veicolo usato", "N5",
                    "0.00", "0.00"));
            }
        }

        assertEquals(66, rows.size());
        Map<String,Object> preview = AnteprimaEconomicaDelegata.genera(rows);
        Map<String,Object> totals = (Map<String,Object>) preview.get("totali");
        assertEquals(50, ((Number) totals.get("documentiDistinti")).intValue());
        assertEquals(66, ((Number) totals.get("righeEconomiche")).intValue());

        Map<String,Map<String,Object>> byCategory = new HashMap<>();
        for (Map<String,Object> group : (List<Map<String,Object>>) preview.get("gruppi")) {
            byCategory.putIfAbsent((String) group.get("categoria"), group);
        }
        assertCategory(rows, preview, "RICAMBI_RIPARAZIONI", 9, "3466.56", "625.12");
        assertCategory(rows, preview, "PRATICHE_TRASFERIMENTO", 14, "3615.01", "124.39");
        assertCategory(rows, preview, "CARBURANTE", 5, "625.18", "112.75");
        assertCategory(rows, preview, "STAMPANTE", 5, "795.42", "206.25");
        assertCategory(rows, preview, "COMMERCIALISTA", 5, "795.42", "206.25");
        assertCategory(rows, preview, "LAVAGGI_CARD", 5, "795.42", "78.66");

        assertCategory(rows, preview, "PASTO", 5, "795.42", "78.67");
        assertCombinedCategories(rows, Set.of("STAMPANTE", "COMMERCIALISTA", "LAVAGGI_CARD", "PASTO"),
            20, "3181.68", "569.83");
        assertMoney("9456.34", totals.get("imponibileEconomicoAttribuito"));
        assertMoney("10888.43", totals.get("totaleRiepiloghiAttribuito"));
        assertMoney("10888.43", totals.get("totaleLordoEconomicoAttribuito"));
        assertMoney("10888.43", totals.get("totaleDocumentiUnivoci"));
        assertMoney("1432.09", totals.get("impostaEconomicaAttribuita"));
        assertEquals("Q3-DELEGATO-5", preview.get("versioneMotore"));
        Map<String,Object> repairGroupCheck = ((List<Map<String,Object>>) preview.get("gruppi")).stream()
            .filter(group -> "RICAMBI_RIPARAZIONI".equals(group.get("categoria"))).findFirst().orElseThrow();
        assertMoney("2841.44", repairGroupCheck.get("imponibileXml"));
        assertMoney("625.12", repairGroupCheck.get("impostaXml"));
        assertMoney("3466.56", repairGroupCheck.get("totaleLordoXml"));
        Map<String,Object> repairGroup = ((List<Map<String,Object>>) preview.get("gruppi")).stream()
            .filter(group -> "RICAMBI_RIPARAZIONI".equals(group.get("categoria"))).findFirst().orElseThrow();
        assertTrue(((List<String>) repairGroup.get("fornitoriPiva")).contains(PIVA_ANONIMA));
        assertTrue(((List<String>) repairGroup.get("descrizioniNormalizzate")).contains("RICAMBIO FILTRO OLIO"));
        // These reference amounts are gross document totals, inclusive of the separately exposed VAT.
        // The fixture derives taxable bases as gross minus VAT; it never stores gross in imponibile.


        assertMoney("412.50", totals.get("creditoPotenzialeNonValidato"));
        assertMoney("914.91", totals.get("creditoSospeso"));
        assertMoney("1432.09", totals.get("ivaXml"));
        assertEquals(Boolean.FALSE, preview.get("applicato"));
        assertEquals(Boolean.FALSE, preview.get("validazioneFiscaleEseguita"));
    }


    @Test void contaUnaVoltaIlRiepilogoSorgenteEspansoInPiuRigheEconomiche() {
        AnteprimaEconomicaDelegata.Riga first = new AnteprimaEconomicaDelegata.Riga(
            91L, "RIPARAZIONI", "Ricambio filtro", "ACQUISTO", null,
            new BigDecimal("60.00"), new BigDecimal("13.20"), null,
            false, false, false, false, true, false, false, PIVA_ANONIMA, "91:RIEPILOGO:0");
        AnteprimaEconomicaDelegata.Riga second = new AnteprimaEconomicaDelegata.Riga(
            91L, "RIPARAZIONI", "Manodopera officina", "ACQUISTO", null,
            new BigDecimal("40.00"), new BigDecimal("8.80"), null,
            false, false, false, false, true, false, false, PIVA_ANONIMA, "91:RIEPILOGO:0");
        Map<String,Object> totals = (Map<String,Object>) AnteprimaEconomicaDelegata.genera(List.of(first, second)).get("totali");
        assertEquals(1, ((Number) totals.get("riepiloghiIva")).intValue());
        assertEquals(2, ((Number) totals.get("righeEconomiche")).intValue());
    }

    @Test void additivoNonAlimentaIlGruppoCarburante() {
        List<AnteprimaEconomicaDelegata.Riga> rows = List.of(
            riga(1L, "MATERIALI_CONSUMO", "Additivo diesel", null, "100.00", "22.00"),
            riga(2L, "CARBURANTE", "Gasolio autotrazione", null, "100.00", "22.00"));
        Map<String,Object> preview = AnteprimaEconomicaDelegata.genera(rows);
        Set<String> categories = new HashSet<>();
        for (Map<String,Object> group : (List<Map<String,Object>>) preview.get("gruppi"))
            categories.add((String) group.get("categoria"));
        assertTrue(categories.contains("MATERIALI_CONSUMO"));
        assertTrue(categories.contains("CARBURANTE"));
    }

    private static long addGross(List<AnteprimaEconomicaDelegata.Riga> rows, long firstId, int docs,
            String category, String description, String nature, String gross, String tax) {
        BigDecimal[] totals = split(new BigDecimal(gross), docs);
        BigDecimal[] taxes = split(new BigDecimal(tax), docs);
        for (int i = 0; i < docs; i++)
            rows.add(rigaConTotale(firstId + i, category, description, nature,
                totals[i].subtract(taxes[i]).toPlainString(), taxes[i].toPlainString(), totals[i].toPlainString()));
        return firstId + docs;
    }

    private static long addPracticeRows(List<AnteprimaEconomicaDelegata.Riga> rows, long firstId) {
        BigDecimal[] gross = split(new BigDecimal("3615.01"), 14);
        rows.add(rigaConTotale(firstId, "PRATICHE_TRASFERIMENTO", "Pratica trasferimento ruolo ignoto",
            "N1", gross[0].subtract(new BigDecimal("104.68")).toPlainString(), "104.68", gross[0].toPlainString()));
        BigDecimal[] remainingTax = split(new BigDecimal("19.71"), 13);
        for (int i = 1; i < 14; i++)
            rows.add(rigaConTotale(firstId + i, "PRATICHE_TRASFERIMENTO", "Pratica trasferimento ruolo ignoto",
                null, gross[i].subtract(remainingTax[i - 1]).toPlainString(), remainingTax[i - 1].toPlainString(), gross[i].toPlainString()));
        return firstId + 14;
    }

    private static AnteprimaEconomicaDelegata.Riga riga(long id, String category, String description,
            String nature, String taxable, String tax) {
        return new AnteprimaEconomicaDelegata.Riga(id, category, description, "ACQUISTO", nature,
            new BigDecimal(taxable), new BigDecimal(tax), null,
            false, false, false, false, true, false, false, PIVA_ANONIMA);
    }

    private static AnteprimaEconomicaDelegata.Riga rigaConTotale(long id, String category, String description,
            String nature, String taxable, String tax, String gross) {
        return new AnteprimaEconomicaDelegata.Riga(id, category, description, "ACQUISTO", nature,
            new BigDecimal(taxable), new BigDecimal(tax), new BigDecimal(gross),
            false, false, false, false, true, false, false, PIVA_ANONIMA);
    }

    private static BigDecimal[] split(BigDecimal total, int parts) {
        BigDecimal[] values = new BigDecimal[parts];
        BigDecimal allocated = BigDecimal.ZERO.setScale(2);
        for (int i = 0; i < parts; i++) {
            values[i] = i == parts - 1 ? total.subtract(allocated)
                : total.divide(BigDecimal.valueOf(parts), 2, RoundingMode.HALF_UP);
            allocated = allocated.add(values[i]);
        }
        return values;
    }

    private static void assertCategory(List<AnteprimaEconomicaDelegata.Riga> rows,
            Map<String,Object> preview, String category, int expectedDocs, String taxable, String tax) {
        Set<Long> docs = new HashSet<>();
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal base = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        for (AnteprimaEconomicaDelegata.Riga row : rows) {
            Map<String,Object> single = AnteprimaEconomicaDelegata.genera(List.of(row));
            Map<String,Object> group = ((List<Map<String,Object>>) single.get("gruppi")).get(0);
            if (category.equals(group.get("categoria"))) {
                docs.add(row.documentoId());
                base = base.add(row.imponibile());
                vat = vat.add(row.imposta());
                gross = gross.add(row.imponibile()).add(row.imposta());
            }
        }
        assertEquals(expectedDocs, docs.size(), category + " document count");
        assertEquals(new BigDecimal(taxable), gross, category + " gross document total");
        assertEquals(new BigDecimal(taxable).subtract(new BigDecimal(tax)), base, category + " taxable base");
        assertEquals(new BigDecimal(tax), vat, category + " VAT");
    }


    private static void assertCombinedCategories(List<AnteprimaEconomicaDelegata.Riga> rows,
            Set<String> categories, int expectedDocs, String taxable, String tax) {
        Set<Long> docs = new HashSet<>();
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal base = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        for (AnteprimaEconomicaDelegata.Riga row : rows) {
            Map<String,Object> group = ((List<Map<String,Object>>) AnteprimaEconomicaDelegata.genera(List.of(row)).get("gruppi")).get(0);
            if (categories.contains(group.get("categoria"))) {
                docs.add(row.documentoId());
                base = base.add(row.imponibile());
                vat = vat.add(row.imposta());
                gross = gross.add(row.imponibile()).add(row.imposta());
            }
        }
        assertEquals(expectedDocs, docs.size());
        assertEquals(new BigDecimal(taxable), gross);
        assertEquals(new BigDecimal(taxable).subtract(new BigDecimal(tax)), base);
        assertEquals(new BigDecimal(tax), vat);
    }

    private static void assertMoney(String expected, Object actual) {
        assertEquals(new BigDecimal(expected), ((BigDecimal) actual).setScale(2, RoundingMode.HALF_UP));
    }
}
