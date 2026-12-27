package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.RegistrazioneIva;
import com.example.gestionale_auto.iva.model.TrattamentoRigaIva;

import java.math.BigDecimal;
import java.time.LocalDate;

public record RegistroIvaRigaResponse(
    Long registrazioneId,
    Long documentoId,
    String numeroDocumento,
    LocalDate dataDocumento,
    LocalDate dataRegistrazione,
    String registroProtocollo,
    Integer annoProtocollo,
    Long numeroProtocollo,
    RegistrazioneIva.Direzione direzione,
    String tipoDocumentoXml,
    Integer numeroRiga,
    BigDecimal aliquotaIva,
    String natura,
    BigDecimal imponibile,
    BigDecimal imposta,
    TrattamentoRigaIva trattamento,
    BigDecimal percentualeDetraibilita,
    BigDecimal impostaDetraibile,
    String esigibilitaIva,
    String riferimentoNormativo
) {}
