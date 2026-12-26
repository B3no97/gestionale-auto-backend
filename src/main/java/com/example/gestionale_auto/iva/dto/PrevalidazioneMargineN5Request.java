package com.example.gestionale_auto.iva.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record PrevalidazioneMargineN5Request(
    @NotBlank String veicoloId,
    @NotNull @DecimalMin("0.01") @DecimalMax("99.99") BigDecimal aliquotaMargine,
    @NotBlank @Size(max = 1000) String motivo
) {}
