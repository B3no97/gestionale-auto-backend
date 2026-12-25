package com.example.gestionale_auto.amministrazione.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ImportazioneConfermaRequest(
    @NotNull @Valid DocumentoRequest documento,
    @Size(max = 1000000) String datiEstratti
) {}
