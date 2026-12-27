package com.example.gestionale_auto.amministrazione.dto;
import jakarta.validation.constraints.NotBlank; import jakarta.validation.constraints.NotEmpty; import jakarta.validation.constraints.NotNull; import java.util.List;
public record ArchiviazioneCodaErroriRequest(@NotEmpty List<@NotNull Long> importazioneIds,@NotBlank String motivo) {}
