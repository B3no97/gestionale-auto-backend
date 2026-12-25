package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.TrattamentoRigaIva;

import java.math.BigDecimal;

public record RigaRegistrazioneIvaResponse(
    Long id,
    Integer numeroRiga,
    BigDecimal aliquotaIva,
    String natura,
    BigDecimal imponibile,
    BigDecimal imposta,
    String esigibilitaIva,
    String riferimentoNormativo,
    String datiOriginali,
    TrattamentoRigaIva trattamento,
    BigDecimal percentualeDetraibilita
) {}
