package com.example.gestionale_auto.contabilita.model;

/**
 * Fonti quantitative ammesse per la generazione di una bozza contabile da documento.
 * I valori sono volutamente espliciti: una causale non deve stimare importi mancanti.
 */
public enum FonteImportoContabile {
    TOTALE_DOCUMENTO,
    TOTALE_DOCUMENTO_MENO_RITENUTE,
    IMPONIBILE_DOCUMENTO,
    IMPOSTA_DOCUMENTO,
    RITENUTA_DOCUMENTO,
    IMPORTO_ATTO,
    RIEPILOGO_IVA_IMPONIBILE,
    RIEPILOGO_IVA_IMPOSTA
}
