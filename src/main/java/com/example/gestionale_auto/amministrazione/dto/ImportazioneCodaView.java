package com.example.gestionale_auto.amministrazione.dto;

import java.time.Instant;

public record ImportazioneCodaView(
    Long id,
    String nomeOriginale,
    String stato,
    ImportazionePreview preview,
    String errore,
    Long documentoId,
    Instant creatoIl,
    String sha256,
    long dimensioneBytes,
    String origine,
    String batchId,
    String percorsoEntry
) {}
