package com.example.gestionale_auto.iva.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record PropostaAccontoIvaRequest(
    @NotNull @Min(2000) @Max(2100) Integer annoRiferimento,
    @NotBlank @Pattern(regexp = "STORICO|PREVISIONALE|ANALITICO") String metodoCalcolo,
    @NotNull @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal baseCalcolo,
    @NotBlank @Size(max = 500) String riferimentoProva,
    @NotBlank @Pattern(regexp = "[0-9a-fA-F]{64}") String hashProva
) {}
