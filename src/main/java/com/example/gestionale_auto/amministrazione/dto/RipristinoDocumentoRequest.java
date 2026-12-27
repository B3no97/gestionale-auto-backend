package com.example.gestionale_auto.amministrazione.dto;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
public record RipristinoDocumentoRequest(@NotBlank @Size(max=1000) String motivo) {}
