package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.ConfigurazioneIva.RegimeFiscale;
import com.example.gestionale_auto.iva.model.MetodoMargine;
import com.example.gestionale_auto.iva.model.PeriodicitaIva;
import com.example.gestionale_auto.iva.model.StatoConfigurazioneIva;

import java.time.Instant;
import java.time.LocalDate;

public record ConfigurazioneIvaResponse(
    Long id,
    String partitaIva,
    RegimeFiscale regimeFiscale,
    MetodoMargine metodoMargine,
    PeriodicitaIva periodicita,
    StatoConfigurazioneIva stato,
    LocalDate validaDal,
    String note,
    LocalDate dataOpzioneMetodo,
    String riferimentoOpzioneMetodo,
    Instant modificatoIl
) {}
