package com.example.gestionale_auto.amministrazione.dto;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
public record ArchiviazioneDocumentiExecuteRequest(@NotEmpty List<Long> documentoIds, String batchId,
 @NotBlank String previewToken, @NotBlank @Size(max=1000) String motivo,
 @NotBlank @Size(max=80) String operazioneId, String conferma) {}
