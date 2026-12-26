package com.example.gestionale_auto.amministrazione.dto;

import java.util.List;

public record ImportazioneMassivaRiepilogo(
    int selezionati,
    int validi,
    int bloccati,
    int duplicati,
    int acquisto,
    int vendita,
    int daVerificare,
    int anomalie,
    List<Elemento> elementi
) {
    public record Elemento(Long id, String nomeOriginale, String direzione, String esito,
                           boolean confermabile, List<String> motivi, List<String> avvisi) {}
}
