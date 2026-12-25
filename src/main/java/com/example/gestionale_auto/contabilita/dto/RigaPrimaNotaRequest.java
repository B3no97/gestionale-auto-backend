package com.example.gestionale_auto.contabilita.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record RigaPrimaNotaRequest(
    @NotNull Long contoId,
    @NotNull Integer numeroRiga,
    @Size(max = 300) String descrizione,
    @DecimalMin("0.00") BigDecimal dare,
    @DecimalMin("0.00") BigDecimal avere,
    Long anagraficaId
) {
    public RigaPrimaNotaRequest(Long contoId, Integer numeroRiga, String descrizione,
                                BigDecimal dare, BigDecimal avere) {
        this(contoId, numeroRiga, descrizione, dare, avere, null);
    }
}
