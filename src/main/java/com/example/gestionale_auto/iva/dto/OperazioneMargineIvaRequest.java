package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.TipoOperazioneMargineIva;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record OperazioneMargineIvaRequest(
    @NotNull Long autoId,
    @NotNull Long documentoId,
    @NotNull TipoOperazioneMargineIva tipo,
    @NotNull @DecimalMin(value = "0.01") @Digits(integer = 13, fraction = 2) BigDecimal importoLordo,
    @DecimalMin(value = "0.01") @DecimalMax(value = "100.00") @Digits(integer = 3, fraction = 2) BigDecimal aliquotaIva,
    @Size(max = 120) String riferimentoRiga,
    @Size(max = 1000) String note
) {}
