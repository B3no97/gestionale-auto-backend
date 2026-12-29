package com.example.gestionale_auto.amministrazione.model;

import jakarta.persistence.Column;
import jakarta.persistence.Lob;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.FetchType;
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

    @Test
    void veicoloEUnCollegamentoOpzionaleLazyConColonnaDedicata() throws Exception {
        var campo = DocumentoAmministrativo.class.getDeclaredField("veicolo");
        assertNotNull(campo.getAnnotation(ManyToOne.class));
        assertEquals(FetchType.LAZY, campo.getAnnotation(ManyToOne.class).fetch());
        assertEquals("veicolo_id", campo.getAnnotation(JoinColumn.class).name());
        assertTrue(campo.getAnnotation(JoinColumn.class).nullable());
    }


}
