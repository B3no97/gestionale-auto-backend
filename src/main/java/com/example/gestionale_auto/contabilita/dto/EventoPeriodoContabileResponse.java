package com.example.gestionale_auto.contabilita.dto;

import com.example.gestionale_auto.contabilita.model.EventoPeriodoContabile;

import java.time.Instant;

public record EventoPeriodoContabileResponse(
    Long id,
    EventoPeriodoContabile.Tipo tipo,
    String utente,
    String motivo,
    Instant creatoIl
) {}
