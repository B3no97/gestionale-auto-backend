package com.example.gestionale_auto.amministrazione.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

public record ImportazioneConfermaMassivaRequest(
    @NotEmpty @Size(max = 100) List<@Valid ImportazioneConfermaMassivaItemRequest> elementi
) {}
