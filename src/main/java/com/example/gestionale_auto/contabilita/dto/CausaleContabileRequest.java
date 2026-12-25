package com.example.gestionale_auto.contabilita.dto;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CausaleContabileRequest(
    @NotBlank @Size(max = 30) String codice,
    @NotBlank @Size(max = 160) String descrizione,
    @NotNull DocumentoAmministrativo.Tipo tipoDocumento,
    boolean attiva,
    @NotNull @Size(min = 2, max = 100) List<@Valid RigaCausaleContabileRequest> righe,
    Long anagraficaId,
    Boolean autocontabilizza
) {
    public CausaleContabileRequest(String codice, String descrizione,
            DocumentoAmministrativo.Tipo tipoDocumento, boolean attiva,
            List<RigaCausaleContabileRequest> righe) {
        this(codice, descrizione, tipoDocumento, attiva, righe, null, false);
    }

    public CausaleContabileRequest(String codice, String descrizione,
            DocumentoAmministrativo.Tipo tipoDocumento, boolean attiva,
            List<RigaCausaleContabileRequest> righe, Long anagraficaId) {
        this(codice, descrizione, tipoDocumento, attiva, righe, anagraficaId, false);
    }
}
