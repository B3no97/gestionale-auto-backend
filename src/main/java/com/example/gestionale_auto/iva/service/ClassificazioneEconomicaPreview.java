package com.example.gestionale_auto.iva.service;

import java.text.Normalizer;
import java.util.*;
import com.example.gestionale_auto.iva.model.RegolaClassificazioneIva;

/**
 * Classificazione economica primaria a livello documento.
 * La Natura/aliquota IVA non determina la categoria economica: resta un dato fiscale
 * separato, attribuito ai riepiloghi e alle righe XML.
 */
public final class ClassificazioneEconomicaPreview {
    private ClassificazioneEconomicaPreview() {}

    public record EsitoDocumento(String categoria, boolean conflitto, String motivazione) {}

    private record PatternCategoria(String categoria, int priorita, List<String> pattern) {}

    private static final List<PatternCategoria> DIZIONARIO = List.of(
        // Identità del fornitore e descrittori specifici hanno precedenza sui termini generici.
        new PatternCategoria("PRATICHE_TRASFERIMENTO", 125, List.of(
            "AGENZIA PRATICHE", "PRATICHE AUTO", "PRATICA AUTO", "PRATICHE AUTOMOBILISTICHE",
            "AGENZIA AUTOMOBILISTICA", "AGENZIA DISBRIGO PRATICHE", "DISBRIGO PRATICHE AUTO",
            "PRATICA ACQUISTO", "PRATICA VENDITA", "PRATICHE ACQUISTO", "PRATICHE VENDITA",
            "PRA", "PUBBLICO REGISTRO AUTOMOBILISTICO", "MOTORIZZAZIONE", "VOLTURA",
            "TRASFERIMENTO", "PASSAGGIO", "TRASCRIZIONE", "FORMALITA",
            "TRASFERIMENTO PROPRIETA", "PASSAGGIO DI PROPRIETA", "PASSAGGIO PROPRIETA",
            "TRASF", "TRASF DI PROPR", "TRASF PROPR", "TRASF DI PROPRIETA",
            "ART 56", "ASSOLVIMENTO VIRTUALE IMPOSTA", "ASSOLVIMENTO VIRTUALE IMPOSTA DM 28 12 2018",
            "DIRITTI PRA", "DIRITTI MOTORIZZAZIONE", "IMPOSTA PROVINCIALE TRASCRIZIONE",
            "TRASCRIZIONE PRA", "FORMALITA PRA", "VISURA PRA", "EMOLUMENTI PRA",
            "PRATICA AMMINISTRATIVA AUTO", "PRATICHE DI IMMATRICOLAZIONE",
            "IMMATRICOLAZIONE VEICOLO", "ANNOTAZIONE PRA", "AGGIORNAMENTO DOCUMENTI VEICOLO")),
        new PatternCategoria("PRATICHE_TRASFERIMENTO", 85, List.of(
            "SERVIZI AUTOMOBILISTICI", "AUTOMOBILE CLUB", "ACI SERVIZI",
            "VISURA PRA", "TRASCRIZIONE PRA", "EMOLUMENTI", "DIRITTI DI SEGRETERIA", "IPT")),
        // La parola pratica da sola è un indizio debole: non prevale su segnali contabili o tecnici.
        new PatternCategoria("PRATICHE_TRASFERIMENTO", 55, List.of("PRATICA", "PRATICHE")),
        new PatternCategoria("RICAMBI_RIPARAZIONI", 95, List.of(
            "RICAMBI", "RICAMBIO", "RICAMBIO AUTO", "OFFICINA", "AUTORICAMBI", "RIPARAZIONE", "RIPARAZIONE AUTO",
            "MANODOPERA", "PNEUMATICI", "GOMMISTA", "CARROZZERIA", "TAGLIANDO")),
        new PatternCategoria("PUBBLICITA_SUBITO", 100, List.of(
            "SUBITO", "PUBBLICITA", "INSERZIONI", "ANNUNCI ONLINE", "ANNUNCIO", "PROMOZIONE ANNUNCI")),
        new PatternCategoria("COMMERCIALISTA", 100, List.of(
            "COMMERCIALISTA", "STUDIO TRIBUTARIO", "DOTTORE COMMERCIALISTA", "CONSULENZA FISCALE", "CONSULENZA TRIBUTARIA",
            "TENUTA CONTABILITA", "ELABORAZIONE CONTABILITA", "ELABORAZIONE DATI CONTABILI",
            "CASSA PREVIDENZIALE", "CONTRIBUTO CASSA", "SERVIZI CONTABILI",
            "ADEMPIMENTI FISCALI", "DICHIARAZIONE IVA", "DICHIARAZIONE REDDITI",
            "COMPENSO CONTABILE", "ONORARIO COMMERCIALISTA")),
        // Indicatori fiscali/contabili forti: prevalgono su ogni riferimento generico a pratica.
        new PatternCategoria("COMMERCIALISTA", 150, List.of(
            "ELABORAZIONI CONTABILI", "ELABORAZIONE CONTABILE", "MODELLO UNICO",
            "MODELLO 770", "MODELLO770", "IRAP", "ISA", "BILANCIO",
            "SPESE ART 15", "SPESE ART. 15", "DICHIARAZIONE REDDITI",
            "ADEMPIMENTI FISCALI", "CASSA PREVIDENZIALE", "TENUTA CONTABILITA")),
        new PatternCategoria("STAMPANTE", 100, List.of(
            "STAMPANTE", "STAMPANTE LASER", "STAMPANTE MULTIFUNZIONE", "TONER", "CARTUCCIA",
            "CARTUCCE", "FUSORE STAMPANTE", "TAMBURO STAMPANTE", "CARTA PER STAMPANTE",
            "MATERIALE DI STAMPA", "CONSUMABILI STAMPANTE", "APPARECCHIATURA DI STAMPA",
            "DISPOSITIVO MULTIFUNZIONE", "MULTIFUNZIONE")),
        // Indicatori tecnici specifici del dispositivo, anche senza il sostantivo stampante.
        new PatternCategoria("STAMPANTE", 150, List.of(
            "EPSON", "EPSO", "INKJET", "MF INKJET", "ADF WIFI", "ADF WI FI",
            "SCANNER ADF", "MFP", "ECOTANK", "WORKFORCE")),
        new PatternCategoria("LAVAGGI_CARD", 100, List.of(
            "AUTOLAVAGGIO", "LAVAGGIO AUTO", "LAVAGGI", "CARD LAVAGGIO", "VOUCHER LAVAGGIO",
            "RICARICA CARD LAVAGGIO", "CAR WASH", "WASH CARD", "ICON WASH", "ICONWASH",
            "ICON WASH CARD", "PULIZIA VEICOLI",
            "PULIZIA AUTO", "IGIENIZZAZIONE AUTO", "SANIFICAZIONE VEICOLO", "DETAILING AUTO")),
        new PatternCategoria("PASTO", 100, List.of(
            "RISTORANTE", "RISTORAZIONE", "BAR", "TRATTORIA", "PIZZERIA", "MENSA",
            "PASTO", "PRANZO", "CENA", "SOMMINISTRAZIONE ALIMENTI", "SOMMINISTRAZIONE BEVANDE",
            "SERVIZIO CATERING", "CONSUMAZIONE", "COPERTO")),
        new PatternCategoria("CARBURANTE", 90, List.of(
            "CARBURANTE", "BENZINA", "GASOLIO", "DIESEL", "GPL", "METANO")),
        new PatternCategoria("RICAMBI_RIPARAZIONI", 110, List.of(
            "ADDITIVO", "ADBLUE", "UREA", "LUBRIFICANTE", "OLIO MOTORE", "LIQUIDO REFRIGERANTE",
            "MATERIALI VEICOLO", "MATERIALI OFFICINA", "CONSUMABILI AUTO")),
        new PatternCategoria("PRATICHE_TRASFERIMENTO", 70, List.of(
            "DIRITTI AGENZIA", "PRESTAZIONE AGENZIA", "PRATICHE AMMINISTRATIVE AUTO")),
        new PatternCategoria("VEICOLO_NON_N5", 75, List.of(
            "ACQUISTO VEICOLO", "VENDITA VEICOLO", "AUTOVETTURA USATA", "AUTOCARRO USATO")),
        new PatternCategoria("SPESE_ACCESSORIE", 50, List.of("TRASPORTO DOCUMENTI", "SPESE ACCESSORIE"))
    );

    public static String normalizzaDescrizione(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value.trim().toUpperCase(Locale.ROOT), Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "").replaceAll("[^A-Z0-9]+", " ").trim().replaceAll("\\s+", " ");
    }

    public static String normalizzaPartitaIva(String value) {
        return value == null ? "" : value.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    /**
     * Classifica l'intero documento su fornitore + insieme delle descrizioni.
     * Le Nature N1/N4/N2/N3/N6 non spostano mai la categoria; N5 è categoria primaria
     * solo quando tutti i riepiloghi/righe fiscali del documento sono N5.
     */
    public static EsitoDocumento classificaDocumento(String fornitore, String descrizioni, Collection<String> nature) {
        String supplier = normalizzaDescrizione(fornitore);
        String descriptions = normalizzaDescrizione(descrizioni);
        String all = (supplier + " " + descriptions).trim();
        Set<String> normalizedNature = new HashSet<>();
        if (nature != null) for (String n : nature) {
            String value = normalizzaDescrizione(n);
            if (!value.isBlank()) normalizedNature.add(value);
        }
        if (!normalizedNature.isEmpty() && normalizedNature.stream().allMatch("N5"::equals))
            return new EsitoDocumento("VEICOLO_N5", false, "Tutti i riepiloghi del documento hanno Natura N5.");

        Map<String,Integer> scores = new TreeMap<>();
        for (PatternCategoria rule : DIZIONARIO) {
            boolean supplierMatch = containsAny(supplier, rule.pattern());
            boolean descriptionMatch = containsAny(descriptions, rule.pattern());
            if (supplierMatch) scores.merge(rule.categoria(), rule.priorita() + 20, Math::max);
            if (descriptionMatch) scores.merge(rule.categoria(), rule.priorita(), Math::max);
        }
        if (scores.isEmpty()) {
            if (all.isBlank()) return new EsitoDocumento("SERVIZI_GENERALI_DA_VERIFICARE", false,
                "Fornitore e descrizioni non disponibili.");
            return new EsitoDocumento("ALTRI_SERVIZI_GENERALI", false,
                "Nessun pattern specifico riconosciuto; categoria generale provvisoria.");
        }
        int max = scores.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        List<String> winners = scores.entrySet().stream().filter(e -> e.getValue() == max)
            .map(Map.Entry::getKey).toList();
        if (winners.size() != 1) return new EsitoDocumento("CONFLITTO_CLASSIFICAZIONE", true,
            "Pattern economici discordanti con pari priorità: " + String.join(", ", winners)
                + ". Necessaria verifica manuale; nessuna categoria primaria assegnata.");
        return new EsitoDocumento(winners.get(0), false,
            "Categoria assegnata a livello documento da identità fornitore e insieme delle descrizioni; priorità " + max + ".");
    }

    /** Compatibilità per i chiamanti legacy: la classificazione usa comunque il contesto aggregato fornito. */
    public static String categoria(String natura, String descrizioni) {
        return classificaDocumento("", descrizioni, natura == null ? List.of() : List.of(natura)).categoria();
    }

    /** Regole approvate: applicate una sola volta sul documento, mai su singole righe. */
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
            if (rule.getDirezione() != null && !rule.getDirezione().isBlank()
                    && !rule.getDirezione().equalsIgnoreCase(direzione)) continue;
            if (rule.getNatura() != null && !rule.getNatura().isBlank()
                    && !rule.getNatura().equalsIgnoreCase(Objects.toString(natura, ""))) continue;
            String pattern = normalizzaDescrizione(rule.getDescrizioneContiene());
            if (pattern.isBlank() || !descNorm.contains(pattern)) continue;
            String classification = Objects.toString(rule.getClassificazione(), "").toUpperCase(Locale.ROOT);
            if (classification.contains("RIPARAZIONE") || classification.contains("RICAMB")) matches.add("RICAMBI_RIPARAZIONI");
            else if (classification.contains("ACCESSORIA") || classification.contains("TRASFER") || classification.contains("PRATIC")) matches.add("PRATICHE_TRASFERIMENTO");
            else if (classification.contains("ACQUISTO_VEICOLO") || classification.contains("VENDITA_VEICOLO")) matches.add("VEICOLO_NON_N5");
        }
        return matches.size() > 1 ? "CONFLITTO_CLASSIFICAZIONE" : matches.size() == 1 ? matches.iterator().next() : null;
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
                || "ALTRI_SERVIZI_GENERALI".equals(categoria)
                || "CONFLITTO_CLASSIFICAZIONE".equals(categoria)) return "BASSA";
        return descrizioni == null || descrizioni.isBlank() ? "BASSA" : "MEDIA";
    }

    private static boolean containsAny(String text, List<String> patterns) {
        String padded = " " + text + " ";
        for (String pattern : patterns) {
            String normalized = normalizzaDescrizione(pattern);
            if (normalized.length() <= 3 ? padded.contains(" " + normalized + " ") : text.contains(normalized)) return true;
        }
        return false;
    }
}