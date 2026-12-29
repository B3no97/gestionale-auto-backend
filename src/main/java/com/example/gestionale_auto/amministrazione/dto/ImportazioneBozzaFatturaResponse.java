package com.example.gestionale_auto.amministrazione.dto;

import java.time.Instant;
import java.util.Map;

public record ImportazioneBozzaFatturaResponse(
    Long importazioneId,
    long versione,
    DocumentoRequest documento,
    String direzione,
    Map<String, String> originiCampo,
    Instant salvataIl,
    String salvataDa
) {}
