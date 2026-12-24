package com.example.gestionale_auto.dto;

import com.example.gestionale_auto.model.Auto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Comando applicativo per registrare una permuta completa in un'unica transazione.
 * L'auto ricevuta non deve essere creata prima tramite /api/auto.
 */
@Data
@NoArgsConstructor
public class PermutaCompletaRequest {

    @NotNull
    private Long autoVendutaId;

    @Valid
    @NotNull
    private Auto autoRicevuta;

    @NotNull
    @Positive
    private BigDecimal valoreAutoRicevuta;

    @NotNull
    @Positive
    private BigDecimal prezzoVendita;

    @NotNull
    private LocalDate dataTransazione;

    private String descrizione;
}
