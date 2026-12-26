package com.example.gestionale_auto.iva.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CreaLiquidazioneMargineGlobaleRequest(
    @NotNull LocalDate dal,
    @NotNull LocalDate al,
    @NotNull @DecimalMin("0.00") BigDecimal riportoNegativoIniziale
) {}
