package com.example.gestionale_auto.iva.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record ConfermaRiconciliazioneAnnualeIvaRequest(
    @NotNull @Min(2000) @Max(2100) Integer anno,
    @NotNull @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal saldoDichiarazione,
    @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal interessiDichiarazione,
    @NotNull @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal accontoDichiarato,
    @NotNull @DecimalMin("0.00") @Digits(integer = 13, fraction = 2) BigDecimal versamentiPeriodiciDichiarati,
    @NotBlank @Size(max = 500) String riferimentoDichiarazione,
    @NotBlank @Pattern(regexp = "[0-9a-fA-F]{64}") String hashDichiarazione,
    @NotBlank @Size(max = 1000) String motivo
) {
    public ConfermaRiconciliazioneAnnualeIvaRequest(Integer anno, BigDecimal saldoDichiarazione,
            BigDecimal accontoDichiarato, BigDecimal versamentiPeriodiciDichiarati,
            String riferimentoDichiarazione, String hashDichiarazione, String motivo) {
        this(anno, saldoDichiarazione, null, accontoDichiarato, versamentiPeriodiciDichiarati,
            riferimentoDichiarazione, hashDichiarazione, motivo);
    }
}
