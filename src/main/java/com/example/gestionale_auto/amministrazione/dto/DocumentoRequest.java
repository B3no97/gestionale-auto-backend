package com.example.gestionale_auto.amministrazione.dto;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DocumentoRequest(
    @NotNull DocumentoAmministrativo.Tipo tipo,
    DocumentoAmministrativo.Stato stato,
    @Size(max = 80) String numeroDocumento,
    @NotNull LocalDate dataDocumento,
    LocalDate dataScadenza,
    Long anagraficaId,
    BigDecimal imponibile,
    BigDecimal imposta,
    BigDecimal totale,
    @Size(max = 3) String valuta,
    String descrizione
) {}
