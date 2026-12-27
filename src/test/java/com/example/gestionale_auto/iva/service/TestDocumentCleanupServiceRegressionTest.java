package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.iva.repository.OperazioneMargineIvaRepository;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestDocumentCleanupServiceRegressionTest {
    @Test
    void previewRendeVisibiliSeparatamenteAttiviArchiviatiBloccatiEdEsclusiReali() {
        DocumentoAmministrativo active=testDoc(1L,"TEST-ACTIVE-001",DocumentoAmministrativo.Stato.REGISTRATO);
        DocumentoAmministrativo archived=testDoc(2L,"TEST-ARCHIVED-001",DocumentoAmministrativo.Stato.ARCHIVIATO);
        DocumentoAmministrativo real=testDoc(3L,"FT-REAL-001",DocumentoAmministrativo.Stato.REGISTRATO);
        DocumentoAmministrativoRepository docs=mock(DocumentoAmministrativoRepository.class);
        RegistrazioneIvaRepository regs=mock(RegistrazioneIvaRepository.class);
        OperazioneMargineIvaRepository ops=mock(OperazioneMargineIvaRepository.class);
        PrimaNotaRepository notes=mock(PrimaNotaRepository.class);
        when(docs.findAll()).thenReturn(List.of(active,archived,real));
        when(regs.findAllByDocumentoIdIn(List.of(1L))).thenReturn(List.of());
        when(ops.findAllByDocumentoIdIn(List.of(1L))).thenReturn(List.of());
        when(notes.findAllByDocumentoIdIn(List.of(1L))).thenReturn(List.of());

        Map<String,Object> preview=new TestDocumentCleanupService(docs,regs,ops,notes,new ObjectMapper()).anteprimaCleanup();
        Map<?,?> counts=(Map<?,?>)preview.get("conteggi");
        assertEquals(2,counts.get("documentiTestTotali"));
        assertEquals(1,counts.get("attivi"));
        assertEquals(1,counts.get("archiviati"));
        assertEquals(0,counts.get("esclusi"));
        assertEquals(1,counts.get("eleggibili"));
        assertEquals(List.of(1L),preview.get("documentoIdsEleggibili"));
        assertEquals(List.of(2L),preview.get("documentoIdsArchiviati"));
        assertEquals(List.of(1L),preview.get("documentoIdsAttivi"));
        assertEquals(true,preview.get("soloPrefissoTEST"));
        assertEquals(false,preview.get("eliminazioneFisica"));
        assertEquals(true,preview.get("nessunDatoRealeIncluso"));
    }

    private DocumentoAmministrativo testDoc(Long id,String number,DocumentoAmministrativo.Stato state) {
        DocumentoAmministrativo d=new DocumentoAmministrativo();
        d.setId(id);d.setNumeroDocumento(number);d.setStato(state);
        d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        return d;
    }
}
