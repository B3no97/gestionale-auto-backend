package com.example.gestionale_auto.model;

/**
 * Categoria di un annuncio in vetrina.
 * Il valore è salvato come testo (EnumType.STRING): aggiungere una categoria non richiede migrazioni.
 */
public enum Categoria {
    AUTO,
    MOTO,
    CERCHI_IN_LEGA,
    ALTRO
}
