package com.example.gestionale_auto.amministrazione.dto;
import jakarta.validation.constraints.NotNull; import jakarta.validation.constraints.Size; import java.util.List;
public record OrphanScanRequest(@NotNull @Size(max=10000) List<@Size(max=500) String> oggettiStorage) {}