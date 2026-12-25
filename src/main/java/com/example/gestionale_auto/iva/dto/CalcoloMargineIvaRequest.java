package com.example.gestionale_auto.iva.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CalcoloMargineIvaRequest(
    @NotNull LocalDate dal,
    @NotNull LocalDate al,
    @DecimalMin("0.00") BigDecimal margineNegativoIniziale,
    @Size(max = 1000) String motivoSaldoIniziale
) {}
