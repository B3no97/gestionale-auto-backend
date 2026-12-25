package com.example.gestionale_auto.contabilita.dto;

import com.example.gestionale_auto.contabilita.model.FonteImportoContabile;
import com.example.gestionale_auto.contabilita.model.VersoContabile;

public record RigaCausaleContabileResponse(
    Long id,
    Integer numeroRiga,
    Long contoId,
    String contoCodice,
    String contoDescrizione,
    FonteImportoContabile fonteImporto,
    VersoContabile verso,
    String descrizione,
    boolean associaAnagraficaDocumento
) {}
