package com.example.gestionale_auto.amministrazione.dto;

import com.example.gestionale_auto.iva.dto.RegistrazioneIvaResponse;
import com.example.gestionale_auto.iva.dto.RigaRegistrazioneIvaResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Payload API stabile: non espone entità JPA né associazioni Hibernate. */
public record ConfermaFatturaUnificataResponse(
    Long documentoId, String stato, String statoDocumento, String tipo, String numeroDocumento, LocalDate dataDocumento,
    BigDecimal imponibile, BigDecimal imposta, BigDecimal totale, Long anagraficaId, RiepilogoIva riepilogoIva
) {
    public record RiepilogoIva(
        Long registrazioneId, String stato, String direzione, BigDecimal imponibile,
        BigDecimal imposta, int numeroRighe, boolean idempotente
    ) {}

    public static ConfermaFatturaUnificataResponse da(
            com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo documento,
            java.util.Map<String, Object> esitoIva) {
        Object raw = esitoIva == null ? null : esitoIva.get("registrazione");
        RegistrazioneIvaResponse registrazione = raw instanceof RegistrazioneIvaResponse r ? r : null;
        List<RigaRegistrazioneIvaResponse> righe = registrazione == null || registrazione.righe() == null
            ? List.of() : registrazione.righe();
        BigDecimal imponibileIva = righe.stream().map(RigaRegistrazioneIvaResponse::imponibile)
            .filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal impostaIva = righe.stream().map(RigaRegistrazioneIvaResponse::imposta)
            .filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        RiepilogoIva riepilogo = registrazione == null ? null : new RiepilogoIva(
            registrazione.id(), registrazione.stato() == null ? null : registrazione.stato().name(),
            registrazione.direzione() == null ? null : registrazione.direzione().name(),
            imponibileIva, impostaIva, righe.size(), Boolean.TRUE.equals(esitoIva.get("idempotente"))
        );
        Long anagraficaId = documento.getAnagrafica() == null ? null : documento.getAnagrafica().getId();
        return new ConfermaFatturaUnificataResponse(
            documento.getId(), "FATTURA_CONFERMATA",
            documento.getStato() == null ? null : documento.getStato().name(),
            documento.getTipo() == null ? null : documento.getTipo().name(),
            documento.getNumeroDocumento(), documento.getDataDocumento(),
            documento.getImponibile(), documento.getImposta(), documento.getTotale(), anagraficaId, riepilogo
        );
    }
}
