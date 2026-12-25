package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.StatoLiquidazionePeriodicaIva;

import java.time.Instant;

public record LiquidazionePeriodicaIvaSalvataResponse(
    Long id,
    StatoLiquidazionePeriodicaIva stato,
    LiquidazionePeriodicaIvaProspettoResponse prospetto,
    String creataDa,
    Instant creataIl,
    String confermataDa,
    Instant confermataIl,
    String annullataDa,
    Instant annullataIl,
    String motivoAnnullamento
) {}
