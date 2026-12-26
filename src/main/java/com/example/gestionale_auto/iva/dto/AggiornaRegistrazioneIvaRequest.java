package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.RegistrazioneIva;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public record AggiornaRegistrazioneIvaRequest(
    @NotNull LocalDate dataRegistrazione,
    @NotNull RegistrazioneIva.Direzione direzione,
    @NotNull @Size(min = 1, max = 100) List<@Valid RigaRegistrazioneIvaRequest> righe,
    @Size(max = 4000) String motivoModifica
) {}
