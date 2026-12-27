package com.example.gestionale_auto.amministrazione.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record RipristinoDocumentoRequest(@NotBlank String motivo, @NotNull Long versioneAttesa) {}
