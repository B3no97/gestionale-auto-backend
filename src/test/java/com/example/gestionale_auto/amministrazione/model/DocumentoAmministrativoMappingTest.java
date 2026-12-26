package com.example.gestionale_auto.amministrazione.model;

import jakarta.persistence.Column;
import jakarta.persistence.Lob;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DocumentoAmministrativoMappingTest {

    @Test
    void datiEstrattiDichiaraLongtextEsplicitamente() throws Exception {
        var campo = DocumentoAmministrativo.class.getDeclaredField("datiEstratti");
        Column colonna = campo.getAnnotation(Column.class);

        assertNotNull(campo.getAnnotation(Lob.class));
        assertNotNull(colonna);
        assertEquals("dati_estratti", colonna.name());
        assertEquals("LONGTEXT", colonna.columnDefinition());
    }

    @Test
    void anteprimaJsonImportazioneMantieneLongtextEsplicito() throws Exception {
        var campo = ImportazioneDocumentale.class.getDeclaredField("anteprimaJson");
        Column colonna = campo.getAnnotation(Column.class);

        assertNotNull(campo.getAnnotation(Lob.class));
        assertNotNull(colonna);
        assertEquals("anteprima_json", colonna.name());
        assertEquals("LONGTEXT", colonna.columnDefinition());
    }
}
