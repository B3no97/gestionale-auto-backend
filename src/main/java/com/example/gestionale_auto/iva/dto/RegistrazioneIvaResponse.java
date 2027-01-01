package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.RegistrazioneIva;
import com.example.gestionale_auto.iva.model.StatoRegistrazioneIva;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record RegistrazioneIvaResponse(
    Long id,
    Long documentoId,
    String numeroDocumento,
    LocalDate dataDocumento,
    RegistrazioneIva.Direzione direzione,
    LocalDate dataRegistrazione,
    LocalDate dataRicezione,
    LocalDate dataCompetenzaDetrazione,
    String registroProtocollo,
    Integer annoProtocollo,
    Long numeroProtocollo,
    String tipoDocumentoXml,
    String valuta,
    StatoRegistrazioneIva stato,
    String avvisi,
    List<RigaRegistrazioneIvaResponse> righe,
    Instant creatoIl,
    Instant modificatoIl
) {
    public RegistrazioneIvaResponse(Long id, Long documentoId, String numeroDocumento, LocalDate dataDocumento,
            RegistrazioneIva.Direzione direzione, LocalDate dataRegistrazione, String registroProtocollo,
            Integer annoProtocollo, Long numeroProtocollo, String tipoDocumentoXml, String valuta,
            StatoRegistrazioneIva stato, String avvisi, List<RigaRegistrazioneIvaResponse> righe,
            Instant creatoIl, Instant modificatoIl) {
        this(id, documentoId, numeroDocumento, dataDocumento, direzione, dataRegistrazione, null, null,
            registroProtocollo, annoProtocollo, numeroProtocollo, tipoDocumentoXml, valuta, stato, avvisi,
            righe, creatoIl, modificatoIl);
    }
}
