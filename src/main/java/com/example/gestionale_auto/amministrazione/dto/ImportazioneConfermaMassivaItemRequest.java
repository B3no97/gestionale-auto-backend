package com.example.gestionale_auto.amministrazione.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record ImportazioneConfermaMassivaItemRequest(
    @NotNull Long id,
    @NotNull @Valid ImportazioneConfermaRequest conferma
) {}
