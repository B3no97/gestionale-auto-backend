package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.ConfigurazioneIva.RegimeFiscale;
import com.example.gestionale_auto.iva.model.MetodoMargine;
import com.example.gestionale_auto.iva.model.PeriodicitaIva;
import com.example.gestionale_auto.iva.model.StatoConfigurazioneIva;
import com.example.gestionale_auto.iva.model.RegimeVersamentoTrimestrale;

import java.time.Instant;
import java.time.LocalDate;

public record ConfigurazioneIvaResponse(
    Long id,
    String partitaIva,
    RegimeFiscale regimeFiscale,
    MetodoMargine metodoMargine,
    PeriodicitaIva periodicita,
    RegimeVersamentoTrimestrale regimeVersamentoTrimestrale,
    StatoConfigurazioneIva stato,
    LocalDate validaDal,
    String note,
    Instant modificatoIl
) {
}
