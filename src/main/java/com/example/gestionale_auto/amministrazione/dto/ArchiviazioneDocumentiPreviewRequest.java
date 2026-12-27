package com.example.gestionale_auto.amministrazione.dto;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
public record ArchiviazioneDocumentiPreviewRequest(@NotEmpty List<Long> documentoIds, String batchId) {}
