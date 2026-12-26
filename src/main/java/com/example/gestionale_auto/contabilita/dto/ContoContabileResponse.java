package com.example.gestionale_auto.contabilita.dto;

import com.example.gestionale_auto.contabilita.model.ClasseConto;
import com.example.gestionale_auto.contabilita.model.TipoPartitarioConto;

public record ContoContabileResponse(
    Long id,
    String codice,
    String descrizione,
    ClasseConto classe,
    Long contoPadreId,
    String contoPadreCodice,
    boolean movimentabile,
    boolean attivo,
    TipoPartitarioConto tipoPartitario
) {}
