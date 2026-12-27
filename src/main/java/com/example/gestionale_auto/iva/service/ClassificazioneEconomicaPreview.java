package com.example.gestionale_auto.iva.service;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** Heuristics for a read-only economic preview. Never confirms a fiscal treatment. */
public final class ClassificazioneEconomicaPreview {
    private ClassificazioneEconomicaPreview() {}

    public static String categoria(String natura, String descrizioni) {
        String n = normalizza(natura);
        String d = normalizza(descrizioni);
        if ("N5".equals(n)) return "VEICOLO_N5";

        Set<String> categorie = new LinkedHashSet<>();
        if (contiene(d, "riparaz", "manodopera", "officina", "ricambio", "pneumatic", "carrozzer", "tagliando"))
            categorie.add("RIPARAZIONI");
        if (contiene(d, "spese accessorie", "trasporto", "trasferimento", "provvig", "commission", "passaggio proprieta"))
            categorie.add("SPESE_ACCESSORIE");
        if (contiene(d, "autovettura", "autocarro", "automobile", "veicolo usato", "acquisto veicolo", "vendita veicolo"))
            categorie.add("VEICOLO_NON_N5");

        if (categorie.size() > 1) return "MISTO_DA_VERIFICARE";
        if (categorie.size() == 1) return categorie.iterator().next();
        return "SERVIZI_GENERALI_DA_VERIFICARE";
    }

    public static String tipologiaSpeciale(String tipoDocumentoXml, String natura) {
        String td = normalizza(tipoDocumentoXml);
        String n = normalizza(natura);
        if ("TD04".equals(td) || "TD05".equals(td)) return "NOTE_CREDITO_DEBITO";
        if ("TD02".equals(td) || "TD03".equals(td)) return "ACCONTI";
        if ("PERMUTA".equals(td)) return "PERMUTE";
        if ("N3.1".equals(n) || "N3.2".equals(n) || "N3.3".equals(n) || "N3.4".equals(n)
                || "N3.5".equals(n) || "N3.6".equals(n)) return "EXPORT_NON_IMPONIBILE";
        if ("TD17".equals(td) || "TD18".equals(td) || "TD19".equals(td)) return "UE_EXTRAUE_REVERSE";
        if (n.startsWith("N6")) return "REVERSE_CHARGE";
        return "ORDINARIO_O_DA_VERIFICARE";
    }

    public static String certezza(String categoria, String descrizioni) {
        if ("VEICOLO_N5".equals(categoria)) return "PROPOSTA_N5_DA_PROVARE";
        if ("SERVIZI_GENERALI_DA_VERIFICARE".equals(categoria)
                || "MISTO_DA_VERIFICARE".equals(categoria)) return "BASSA";
        return descrizioni == null || descrizioni.isBlank() ? "BASSA" : "MEDIA";
    }

    private static boolean contiene(String testo, String... parole) {
        for (String parola : parole) if (testo.contains(parola)) return true;
        return false;
    }

    private static String normalizza(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }
}
