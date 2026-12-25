package com.example.gestionale_auto.iva.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CreaLiquidazionePeriodicaIvaRequest(
    @NotNull LocalDate dal,
    @NotNull LocalDate al,
    @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal creditoPrecedente
) {}
