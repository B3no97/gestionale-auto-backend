package com.example.gestionale_auto.service;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Indirizzo descrittivo di una scheda: "20-jeep-compass-2018".
 * Le regole sono le stesse del sito (src/app/shared/slug-auto.ts): se cambiano qui vanno
 * cambiate anche lì, altrimenti la sitemap e il canonical delle pagine non coincidono.
 */
final class SlugAuto {

    private SlugAuto() {}

    /** Minuscolo, senza accenti, parole separate da un trattino. */
    static String testo(String testo) {
        if (testo == null) {
            return "";
        }
        String senzaAccenti = Normalizer.normalize(testo, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return senzaAccenti.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
    }

    /** "20-jeep-compass-2018"; l'anno è omesso se manca. Senza marca e modello resta solo l'id. */
    static String auto(Long id, String marca, String modello, Integer anno) {
        String resto = testo((marca == null ? "" : marca) + " " + (modello == null ? "" : modello)
                + " " + (anno == null || anno == 0 ? "" : anno.toString()));
        return resto.isEmpty() ? String.valueOf(id) : id + "-" + resto;
    }
}
