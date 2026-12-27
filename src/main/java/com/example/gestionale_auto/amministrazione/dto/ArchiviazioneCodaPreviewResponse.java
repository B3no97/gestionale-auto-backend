package com.example.gestionale_auto.amministrazione.dto;
import java.util.List;
public record ArchiviazioneCodaPreviewResponse(String previewToken, int selezionati, int archiviabili, int bloccati,
 List<Elemento> elementi) {
 public record Elemento(Long importazioneId, String nomeOriginale, String stato, String origine, String batchId,
  String sha256, Long documentoId, List<String> blocchi, String fingerprint) {}
}
