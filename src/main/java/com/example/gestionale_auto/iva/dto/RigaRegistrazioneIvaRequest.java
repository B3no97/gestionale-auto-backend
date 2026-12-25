package com.example.gestionale_auto.iva.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record RigaRegistrazioneIvaRequest(
    Long id,
    @NotNull Integer numeroRiga,
    @DecimalMin("0.0000") @DecimalMax("100.0000") BigDecimal aliquotaIva,
    @Size(max = 4) String natura,
    @NotNull BigDecimal imponibile,
    @NotNull BigDecimal imposta,
    @Size(max = 1) String esigibilitaIva,
    @Size(max = 1000) String riferimentoNormativo
) {}
