package com.example.gestionale_auto.amministrazione.dto;
import java.util.List;
public record ImportazioneZipAnteprimaResponse(String sha256Archivio, int entries, int fileXml,
 int metadataIgnorati, int documentiAnalizzati, int errori, List<ImportazioneZipElemento> elementi) {}
