package com.example.gestionale_auto.amministrazione.dto;

/** Stato pubblico dell'automazione contabile associata a un documento già acquisito. */
public record AutomazioneContabileView(
    String stato,
    String motivazione,
    Long primaNotaId,
    Long causaleId,
    String codiceCausale,
    boolean autocontabilizzazioneRichiesta,
    boolean autocontabilizzata,
    boolean retryConsentito
) {}
