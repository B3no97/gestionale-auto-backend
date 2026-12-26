package com.example.gestionale_auto.iva.dto;

import com.example.gestionale_auto.iva.model.TipoOperazioneMargineIva;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record LiquidazioneMargineGlobaleResponse(
    LocalDate dal,
    LocalDate al,
    String periodicita,
    BigDecimal corrispettiviVendita,
    BigDecimal acquisti,
    BigDecimal riparazioni,
    BigDecimal speseAccessorie,
    BigDecimal rettificheAcquisti,
    BigDecimal rettificheVendite,
    BigDecimal margineDelPeriodo,
    BigDecimal eccedenzaNegativaIniziale,
    BigDecimal margineDopoRiporto,
    BigDecimal marginePositivoLordo,
    BigDecimal imponibileMargineTotale,
    BigDecimal ivaMargineTotale,
    BigDecimal eccedenzaNegativaDaRiportare,
    int operazioniConsiderate,
    List<DettaglioOperazioneMargine> dettagli,
    List<RipartizioneMargineAliquota> ripartizioneAliquote,
    String avvertenza
) {
    public record DettaglioOperazioneMargine(
        Long operazioneId,
        Long autoId,
        String targa,
        Long documentoId,
        String numeroDocumento,
        LocalDate dataOperazione,
        TipoOperazioneMargineIva tipo,
        BigDecimal importo,
        BigDecimal aliquotaIva,
        String effettoSulCalcolo
    ) {}

    public record RipartizioneMargineAliquota(
        BigDecimal aliquotaIva,
        BigDecimal corrispettivi,
        BigDecimal percentualeRipartizione,
        BigDecimal margineLordo,
        BigDecimal imponibile,
        BigDecimal imposta
    ) {}
}
