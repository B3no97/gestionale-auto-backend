package com.example.gestionale_auto.iva.dto;

import java.math.BigDecimal;
import java.util.List;

public record RevisioneIvaDocumentoRequest(
    String direzione,
    String motivo,
    List<RigaRevisioneIvaRequest> righe
) {
    public record RigaRevisioneIvaRequest(
        Integer numeroRiga,
        String trattamento,
        BigDecimal imponibileConfermato,
        BigDecimal impostaConfermata,
        BigDecimal percentualeDetraibilita,
        BigDecimal aliquotaConfermata,
        String classificazione,
        boolean ammessaAlMargine,
        String tipoSpesa,
        String veicoloId,
        BigDecimal aliquotaMargine,
        String documentoOrigineId
    ) {}
}
