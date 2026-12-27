package com.example.gestionale_auto.iva.dto;

import java.time.LocalDate;
import java.util.List;

public record RevisioneIvaMassivaRequest(
    LocalDate dal,
    LocalDate al,
    List<Long> documentoIds,
    String previewToken,
    String operazioneId
) {
    public RevisioneIvaMassivaRequest(LocalDate dal, LocalDate al, List<Long> documentoIds) {
        this(dal, al, documentoIds, null, null);
    }
}
