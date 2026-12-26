package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.RegistrazioneIva;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public record CreaRegistrazioneIvaManualeRequest(
    LocalDate dataRegistrazione,
    @NotNull RegistrazioneIva.Direzione direzione,
    @Size(max = 10) String tipoDocumentoXml,
    @NotEmpty List<@Valid RigaRegistrazioneIvaRequest> righe,
    @Size(max = 1000) String motivo
) {}
