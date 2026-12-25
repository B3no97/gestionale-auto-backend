package com.example.gestionale_auto.iva.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CreaMovimentoF24Request(
    @NotNull LocalDate dataPagamento,
    @Size(max = 100) String protocollo,
    @NotBlank @Size(max = 10) String codiceTributo,
    @NotNull @Min(2000) @Max(2100) Integer annoRiferimento,
    @NotNull @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal importoDebito,
    @NotNull @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal importoCredito,
    Long liquidazioneId,
    @Size(max = 1000) String note
) {}
