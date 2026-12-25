package com.example.gestionale_auto.amministrazione.dto;

import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AnagraficaRequest(
    @NotBlank @Size(max = 160) String denominazione,
    @NotNull AnagraficaAmministrativa.Ruolo ruolo,
    @Size(max = 30) String partitaIva,
    @Size(max = 30) String codiceFiscale,
    @Size(max = 200) String indirizzo,
    @Size(max = 100) String comune,
    @Size(max = 10) String cap,
    @Size(max = 2) String provincia,
    @Email @Size(max = 160) String email,
    @Size(max = 30) String telefono,
    @Size(max = 160) String pec,
    @Size(max = 7) String codiceSdi,
    String note
) {}
