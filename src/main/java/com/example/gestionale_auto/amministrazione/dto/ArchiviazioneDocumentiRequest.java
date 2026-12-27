package com.example.gestionale_auto.amministrazione.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record ArchiviazioneDocumentiRequest(
    @NotEmpty List<@NotNull Long> documentoIds,
    @NotBlank String tokenAnteprima,
    @NotBlank String motivo
) {}
