package com.example.gestionale_auto.amministrazione.dto;

import java.util.List;
import java.util.Map;

public record CompilazioneManualeResponse(
    Long importazioneId,
    Long versione,
    String stato,
    Map<String, Object> campi,
    List<String> avvisi,
    Long documentoId,
    boolean duplicato,
    boolean idempotente
) {}
