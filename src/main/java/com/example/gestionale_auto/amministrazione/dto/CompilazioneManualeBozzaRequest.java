package com.example.gestionale_auto.amministrazione.dto;

import java.util.Map;

public record CompilazioneManualeBozzaRequest(
    Long versioneAttesa,
    Map<String, Object> campi,
    Map<String, String> origini,
    Map<String, String> evidenze
) {}
