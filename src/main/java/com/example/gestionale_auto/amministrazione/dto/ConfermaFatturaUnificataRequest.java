package com.example.gestionale_auto.amministrazione.dto;

import com.example.gestionale_auto.iva.dto.PrevalidazioneMargineN5Request;
import com.example.gestionale_auto.iva.dto.RevisioneIvaDocumentoRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.PositiveOrZero;

/** Dati atomici della conferma ordinaria di una fattura. */
public record ConfermaFatturaUnificataRequest(
    @PositiveOrZero long versioneAttesa,
    @Valid RevisioneIvaDocumentoRequest decisioneIva,
    @Valid PrevalidazioneMargineN5Request prevalidazioneN5
) {}
