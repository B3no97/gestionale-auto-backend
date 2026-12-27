package com.example.gestionale_auto.iva.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;

public record RegolaClassificazioneIvaRequest(
    @NotBlank @Size(max=120) String nome,
    @Size(max=16) String pivaFornitore,
    @Pattern(regexp="|ACQUISTO|VENDITA") String direzione,
    @Size(max=8) String tipoDocumento,
    @Size(max=8) String natura,
    @DecimalMin("0.000") @DecimalMax("100.000") BigDecimal aliquota,
    @Size(max=160) String descrizioneContiene,
    Long veicoloId,
    @NotBlank @Size(max=32) String trattamento,
    @NotBlank @Size(max=48) String classificazione,
    @DecimalMin("0.000") @DecimalMax("100.000") BigDecimal percentualeDetraibilita,
    @NotNull Integer priorita,
    LocalDate validaDal,
    LocalDate validaAl
) {}
