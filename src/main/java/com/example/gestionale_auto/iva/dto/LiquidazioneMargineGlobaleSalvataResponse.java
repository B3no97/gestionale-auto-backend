package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.StatoLiquidazioneMargineGlobale;

import java.time.Instant;

public record LiquidazioneMargineGlobaleSalvataResponse(
    Long id,
    StatoLiquidazioneMargineGlobale stato,
    LiquidazioneMargineGlobaleResponse prospetto,
    String creataDa,
    Instant creataIl,
    String confermataDa,
    Instant confermataIl,
    String annullataDa,
    Instant annullataIl,
    String motivoAnnullamento
) {}
