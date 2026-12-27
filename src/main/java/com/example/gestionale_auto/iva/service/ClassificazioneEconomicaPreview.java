package com.example.gestionale_auto.iva.service;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.List;
import java.util.TreeSet;
import com.example.gestionale_auto.iva.model.RegolaClassificazioneIva;
import java.text.Normalizer;

/** Deterministic economic-category recognition, independent from VAT treatment and deductibility. */
public final class ClassificazioneEconomicaPreview {
    private ClassificazioneEconomicaPreview() {}

    public static String normalizzaDescrizione(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value.trim().toUpperCase(Locale.ROOT), Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "").replaceAll("[^A-Z0-9]+", " ").trim().replaceAll("\\s+", " ");
    }

    public static String normalizzaPartitaIva(String value) {
        return value == null ? "" : value.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    public static String categoria(String natura, String descrizioni) {
        String n = normalizzaDescrizione(natura);
        String d = normalizzaDescrizione(descrizioni);
        if ("N5".equals(n)) return "VEICOLO_N5";

        // Specific exclusions must precede generic fuel tokens.
        if (contiene(d, "ADDITIVO", "ADBLUE", "UREA", "LUBRIFICANTE", "OLIO MOTORE", "LIQUIDO REFRIGERANTE"))
            return "MATERIALI_CONSUMO";
        if (contiene(d, "RICAMB", "RIPARAZ", "MANODOPERA", "OFFICINA", "PNEUMATIC", "CARROZZER", "TAGLIANDO"))
            return "RIPARAZIONI";
        if (contiene(d, "PASSAGGIO DI PROPRIETA", "PASSAGGIO PROPRIETA", "PRATICHE AUTO",
                "PRATICA AUTO", "PRATICA TRASFERIMENTO", "AGENZIA PRATICHE", "DIRITTI MOTORIZZAZIONE",
                "DIRITTI PRA", "TRASFERIMENTO PROPRIETA"))
            return "PRATICHE_TRASFERIMENTO";
        if (contiene(d, "AGENZIA", "PROVVIG", "COMMISSION", "SPESE ACCESSORIE", "TRASPORTO"))
            return "SPESE_ACCESSORIE";
        if (contiene(d, "SUBITO", "PUBBLICITA", "INSERZION", "ANNUNCIO")) return "PUBBLICITA_SUBITO";
        if (contiene(d, "STAMPANTE", "TONER", "CARTA STAMP", "CARTUCCIA", "CARTUCCE")) return "STAMPANTE";
        if (contiene(d, "COMMERCIALISTA", "CONSULENZA CONTABILE", "TENUTA CONTABIL")) return "COMMERCIALISTA";
        if (contiene(d, "LAVAGG", "AUTOLAVAGG", "CARD LAVAGG", "VOUCHER LAVAGG")) return "LAVAGGI_CARD";
        if (contiene(d, "CARBURANTE", "BENZINA", "GASOLIO", "DIESEL", "GPL", "METANO")) return "CARBURANTE";
        if (contiene(d, "PASTO", "RISTORANTE", "BAR", "PRANZO", "CENA")) return "PASTO";
        if (contiene(d, "AUTOVETTURA", "AUTOCARRO", "AUTOMOBILE", "VEICOLO USATO",
                "ACQUISTO VEICOLO", "VENDITA VEICOLO")) return "VEICOLO_NON_N5";
        if (d.isBlank()) return "SERVIZI_GENERALI_DA_VERIFICARE";
        return "ALTRI_SERVIZI_GENERALI";
    }

    /** Returns an economic category only when active approved rule patterns agree unambiguously. */
    public static String categoriaDaRegole(List<RegolaClassificazioneIva> regole, String piva,
            String direzione, String natura, String descrizione) {
        if (regole == null || regole.isEmpty()) return null;
        String pivaNorm = normalizzaPartitaIva(piva);
        String descNorm = normalizzaDescrizione(descrizione);
        Set<String> matches = new TreeSet<>();
        for (RegolaClassificazioneIva rule : regole) {
            if (rule.getStato() != RegolaClassificazioneIva.Stato.ATTIVA) continue;
            String rulePiva = normalizzaPartitaIva(rule.getPivaFornitore());
            if (!rulePiva.isBlank() && !rulePiva.equals(pivaNorm)) continue;
            if (rule.getDirezione() != null && !rule.getDirezione().isBlank() && !rule.getDirezione().equalsIgnoreCase(direzione)) continue;
            if (rule.getNatura() != null && !rule.getNatura().isBlank() && !rule.getNatura().equalsIgnoreCase(java.util.Objects.toString(natura, ""))) continue;
            String pattern = normalizzaDescrizione(rule.getDescrizioneContiene());
            if (pattern.isBlank() || !descNorm.contains(pattern)) continue;
            String classification = java.util.Objects.toString(rule.getClassificazione(), "").toUpperCase(Locale.ROOT);
            if (classification.contains("RIPARAZIONE")) matches.add("RIPARAZIONI");
            else if (classification.contains("ACCESSORIA") || classification.contains("TRASFER")) matches.add("PRATICHE_TRASFERIMENTO");
            else if (classification.contains("ACQUISTO_VEICOLO") || classification.contains("VENDITA_VEICOLO")) matches.add("VEICOLO_NON_N5");
        }
        return matches.size() == 1 ? matches.iterator().next() : null;
    }
    public static String tipologiaSpeciale(String tipoDocumentoXml, String natura) {
        String td = normalizzaDescrizione(tipoDocumentoXml);
        String n = natura == null ? "" : natura.trim().toUpperCase(Locale.ROOT).replace(',', '.');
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
                || "ALTRI_SERVIZI_GENERALI".equals(categoria)) return "BASSA";
        return descrizioni == null || descrizioni.isBlank() ? "BASSA" : "MEDIA";
    }

    private static boolean contiene(String testo, String... parole) {
        for (String parola : parole) if (testo.contains(parola)) return true;
        return false;
    }
}
