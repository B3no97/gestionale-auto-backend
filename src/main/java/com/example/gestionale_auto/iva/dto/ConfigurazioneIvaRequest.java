package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.ConfigurazioneIva.RegimeFiscale;
import com.example.gestionale_auto.iva.model.MetodoMargine;
import com.example.gestionale_auto.iva.model.PeriodicitaIva;
import com.example.gestionale_auto.iva.model.StatoConfigurazioneIva;
import com.example.gestionale_auto.iva.model.RegimeVersamentoTrimestrale;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record ConfigurazioneIvaRequest(
    @NotBlank @Pattern(regexp = "\\d{11}") String partitaIva,
    @NotNull RegimeFiscale regimeFiscale,
    @NotNull MetodoMargine metodoMargine,
    @NotNull PeriodicitaIva periodicita,
    RegimeVersamentoTrimestrale regimeVersamentoTrimestrale,
    @NotNull StatoConfigurazioneIva stato,
    LocalDate validaDal,
    @Size(max = 4000) String note
) {
}
