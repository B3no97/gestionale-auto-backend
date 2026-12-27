package com.example.gestionale_auto.amministrazione.dto;
import java.time.Instant;
import java.util.List;
public record ArchiviazioneDocumentiEsito(String operazioneId, int richiesti, int archiviati, int giaArchiviati,
 int bloccati, int errori, Instant completatoIl, List<Elemento> elementi) {
 public record Elemento(Long documentoId, String esito, String messaggio) {}
}
