package com.example.gestionale_auto.amministrazione.dto;

public record VeicoloImportazioneView(
    Long id, String targa, String numeroTelaio, String marca, String modello,
    String stato, String statoVeicolo, String codiceErrore, String messaggio, Integer riga
) {}
