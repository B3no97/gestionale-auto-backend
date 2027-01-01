package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.MetodoMargine;
import com.example.gestionale_auto.iva.model.ProvenienzaAcquisto;
import com.example.gestionale_auto.iva.model.StatoVerificaIva;
import com.example.gestionale_auto.iva.model.TrattamentoIva;

import java.time.Instant;

public record RegimeIvaVeicoloResponse(
    Long id,
    Long autoId,
    String targa,
    String marca,
    String modello,
    Long documentoAcquistoId,
    ProvenienzaAcquisto provenienzaAcquisto,
    TrattamentoIva trattamento,
    MetodoMargine metodoMargine,
    StatoVerificaIva statoVerifica,
    String riferimentoDocumentale,
    String noteVerifica,
    boolean identitaVeicoloVerificata,
    boolean provenienzaVerificata,
    boolean mancataDetraibilitaDocumentata,
    String tipologiaCedente,
    String riferimentoProva,
    String attestazione,
    Instant validatoIl,
    Instant modificatoIl
) {
    public RegimeIvaVeicoloResponse(Long id, Long autoId, String targa, String marca, String modello,
            Long documentoAcquistoId, ProvenienzaAcquisto provenienzaAcquisto, TrattamentoIva trattamento,
            MetodoMargine metodoMargine, StatoVerificaIva statoVerifica, String riferimentoDocumentale,
            String noteVerifica, Instant validatoIl, Instant modificatoIl) {
        this(id, autoId, targa, marca, modello, documentoAcquistoId, provenienzaAcquisto, trattamento,
            metodoMargine, statoVerifica, riferimentoDocumentale, noteVerifica, false, false, false,
            null, null, null, validatoIl, modificatoIl);
    }
}
