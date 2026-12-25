package com.example.gestionale_auto.amministrazione.dto;

/** Esito dell'analisi di una singola fattura contenuta in un archivio ZIP. */
public record ImportazioneZipElemento(
    String nomeFile,
    ImportazionePreview preview,
    String errore
) {}
