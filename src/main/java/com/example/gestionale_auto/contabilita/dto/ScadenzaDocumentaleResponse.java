package com.example.gestionale_auto.contabilita.dto;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.contabilita.model.StatoPrimaNota;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Read model documentale: non rappresenta una partita aperta né un residuo di pagamento. */
public record ScadenzaDocumentaleResponse(
    Long documentoId,
    String numeroDocumento,
    DocumentoAmministrativo.Tipo tipoDocumento,
    DocumentoAmministrativo.Stato statoDocumento,
    LocalDate dataDocumento,
    LocalDate dataScadenza,
    String controparte,
    BigDecimal totaleDocumento,
    String valuta,
    Long primaNotaId,
    StatoPrimaNota statoPrimaNota,
    BigDecimal darePartitarioCollegato,
    BigDecimal averePartitarioCollegato,
    boolean residuoCerto,
    boolean residuoIncerto,
    String statoPagamenti,
    String notaAffidabilita
) {}
