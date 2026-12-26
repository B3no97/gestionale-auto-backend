package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.MetodoMargine;
import com.example.gestionale_auto.iva.model.ProvenienzaAcquisto;
import com.example.gestionale_auto.iva.model.StatoVerificaIva;
import com.example.gestionale_auto.iva.model.TrattamentoIva;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RegimeIvaVeicoloRequest(
    @NotNull ProvenienzaAcquisto provenienzaAcquisto,
    @NotNull TrattamentoIva trattamento,
    @NotNull MetodoMargine metodoMargine,
    @NotNull StatoVerificaIva statoVerifica,
    Long documentoAcquistoId,
    @Size(max = 255) String riferimentoDocumentale,
    @Size(max = 4000) String noteVerifica
) {
}
