package com.example.gestionale_auto.amministrazione.dto;
import java.time.Instant;
import java.util.List;
public record ArchiviazioneCodaEsito(String operazioneId, int richiesti, int archiviati, int bloccati, int errori,
 Instant completatoIl, List<Elemento> elementi) {
 public record Elemento(Long importazioneId, String esito, String messaggio) {}
}
