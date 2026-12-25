package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.EventoRegistrazioneIva;

import java.time.Instant;

public record EventoRegistrazioneIvaResponse(
    Long id,
    EventoRegistrazioneIva.Tipo tipo,
    String utente,
    String motivo,
    String datiPrecedenti,
    String datiSuccessivi,
    Instant creatoIl
) {}
