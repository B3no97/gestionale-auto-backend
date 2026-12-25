package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.TipoOperazioneMargineIva;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record OperazioneMargineIvaRequest(
    @NotNull Long autoId,
    @NotNull Long documentoId,
    @NotNull TipoOperazioneMargineIva tipo,
    @NotNull @DecimalMin(value = "0.01") BigDecimal importoLordo,
    @Size(max = 120) String riferimentoRiga,
    @Size(max = 1000) String note
) {}
