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
    @Size(max = 4000) String noteVerifica,
    Boolean identitaVeicoloVerificata,
    Boolean provenienzaVerificata,
    Boolean mancataDetraibilitaDocumentata,
    @Size(max = 50) String tipologiaCedente,
    @Size(max = 500) String riferimentoProva,
    @Size(max = 1000) String attestazione
) {
    public RegimeIvaVeicoloRequest(ProvenienzaAcquisto provenienzaAcquisto, TrattamentoIva trattamento,
            MetodoMargine metodoMargine, StatoVerificaIva statoVerifica, Long documentoAcquistoId,
            String riferimentoDocumentale, String noteVerifica) {
        this(provenienzaAcquisto, trattamento, metodoMargine, statoVerifica, documentoAcquistoId,
            riferimentoDocumentale, noteVerifica, false, false, false, null, null, null);
    }
}
