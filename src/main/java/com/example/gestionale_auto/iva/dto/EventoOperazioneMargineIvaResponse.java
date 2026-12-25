package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.EventoOperazioneMargineIva;

import java.time.Instant;

public record EventoOperazioneMargineIvaResponse(
    Long id,
    EventoOperazioneMargineIva.Tipo tipo,
    String utente,
    String motivo,
    Instant creatoIl
) {}
