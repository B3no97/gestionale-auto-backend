package com.example.gestionale_auto.iva.dto;

import java.time.LocalDate;

public record RegistrazioneIvaRiepilogoResponse(
    Long documentoId,
    String numeroDocumento,
    LocalDate dataDocumento,
    String tipoDocumento,
    boolean registrazionePresente,
    String motivo
) {}
