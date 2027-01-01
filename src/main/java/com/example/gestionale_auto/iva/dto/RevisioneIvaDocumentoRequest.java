package com.example.gestionale_auto.iva.dto;
import java.math.BigDecimal;
import java.util.List;
import java.time.LocalDate;
public record RevisioneIvaDocumentoRequest(String direzione, String motivo, List<RigaRevisioneIvaRequest> righe,
        LocalDate dataRicezione, LocalDate dataCompetenzaDetrazione) {
    public RevisioneIvaDocumentoRequest(String direzione, String motivo, List<RigaRevisioneIvaRequest> righe) {
        this(direzione, motivo, righe, null, null);
    }
    public record RigaRevisioneIvaRequest(Integer numeroRiga, String trattamento, BigDecimal imponibileConfermato,
        BigDecimal impostaConfermata, BigDecimal percentualeDetraibilita, BigDecimal aliquotaConfermata,
        String classificazione, boolean ammessaAlMargine, String tipoSpesa, String veicoloId,
        BigDecimal aliquotaMargine, String documentoOrigineId) {}
}