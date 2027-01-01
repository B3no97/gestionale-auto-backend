package com.example.gestionale_auto.iva.dto;
import java.math.BigDecimal; import java.time.Instant;
public record RiconciliazioneAccontoIvaResponse(Long id,Long registrazioneAccontoId,Long rigaAccontoId,Long registrazioneFinaleId,Long rigaFinaleId,Long veicoloId,BigDecimal imponibile,BigDecimal imposta,Instant creataIl) {}