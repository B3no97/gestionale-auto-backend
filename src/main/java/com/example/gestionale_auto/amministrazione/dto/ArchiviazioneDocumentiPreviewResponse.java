package com.example.gestionale_auto.amministrazione.dto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
public record ArchiviazioneDocumentiPreviewResponse(String previewToken, int selezionati, int archiviabili,
 int bloccati, BigDecimal totaleArchiviabile, List<Elemento> elementi, List<UsoAnagrafica> anagrafiche) {
 public record Elemento(Long documentoId, String tipo, String numeroDocumento, LocalDate dataDocumento,
  BigDecimal totale, String valuta, String stato, String origine, String batchId, String percorsoEntry,
  List<Long> importazioneIds, List<String> hash, int allegati, List<Collegamento> collegamenti,
  List<String> blocchi, List<String> avvisi, String fingerprint) {}
 public record Collegamento(String tipo, String stato, int conteggio, String dettaglio) {}
 public record UsoAnagrafica(Long anagraficaId, int documentiAttiviFuoriSelezione, String esito) {}
}
