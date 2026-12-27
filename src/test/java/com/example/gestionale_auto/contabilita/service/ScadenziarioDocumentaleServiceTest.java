package com.example.gestionale_auto.contabilita.service;

import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.model.*;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScadenziarioDocumentaleServiceTest {
    @Mock DocumentoAmministrativoRepository documenti;
    @Mock PrimaNotaRepository primeNote;
    @InjectMocks ScadenziarioDocumentaleService service;

    @Test
    void esponeSoloFattiDocumentaliEImportiDellaScritturaCollegataSenzaDedurreResidui() {
        AnagraficaAmministrativa controparte = new AnagraficaAmministrativa();
        controparte.setId(7L);
        controparte.setDenominazione("Fornitore sintetico");

        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(10L);
        documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        documento.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
        documento.setNumeroDocumento("TEST-10");
        documento.setDataDocumento(LocalDate.of(2026, 6, 1));
        documento.setDataScadenza(LocalDate.of(2026, 6, 30));
        documento.setAnagrafica(controparte);
        documento.setTotale(new BigDecimal("122.00"));

        ContoContabile conto = new ContoContabile();
        conto.setTipoPartitario(TipoPartitarioConto.FORNITORE);
        RigaPrimaNota riga = new RigaPrimaNota();
        riga.setConto(conto);
        riga.setAnagrafica(controparte);
        riga.setDare(new BigDecimal("0.00"));
        riga.setAvere(new BigDecimal("122.00"));

        PrimaNota contabilizzata = new PrimaNota();
        contabilizzata.setId(20L);
        contabilizzata.setDocumento(documento);
        contabilizzata.setStato(StatoPrimaNota.CONTABILIZZATA);
        contabilizzata.aggiungiRiga(riga);

        PrimaNota bozza = new PrimaNota();
        bozza.setId(21L);
        bozza.setDocumento(documento);
        bozza.setStato(StatoPrimaNota.BOZZA);

        when(documenti.findAllByOrderByDataDocumentoDescIdDesc()).thenReturn(List.of(documento));
        when(primeNote.findAllByOrderByDataRegistrazioneDescIdDesc()).thenReturn(List.of(bozza, contabilizzata));

        var risultato = service.elenco();

        assertEquals(1, risultato.size());
        var rigaRisultato = risultato.get(0);
        assertEquals(LocalDate.of(2026, 6, 30), rigaRisultato.dataScadenza());
        assertEquals("Fornitore sintetico", rigaRisultato.controparte());
        assertEquals(new BigDecimal("122.00"), rigaRisultato.totaleDocumento());
        assertEquals(20L, rigaRisultato.primaNotaId());
        assertEquals(new BigDecimal("0.00"), rigaRisultato.darePartitarioCollegato());
        assertEquals(new BigDecimal("122.00"), rigaRisultato.averePartitarioCollegato());
        assertFalse(rigaRisultato.residuoCerto());
        assertTrue(rigaRisultato.residuoIncerto());
        assertEquals("NON_VERIFICABILI", rigaRisultato.statoPagamenti());
        assertTrue(rigaRisultato.notaAffidabilita().contains("Residuo non determinabile"));
    }

    @Test
    void nonInventaUnaScadenzaQuandoIlDocumentoNonLaContiene() {
        DocumentoAmministrativo documento = new DocumentoAmministrativo();
        documento.setId(11L);
        documento.setTipo(DocumentoAmministrativo.Tipo.FATTURA_VENDITA);
        documento.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
        documento.setDataDocumento(LocalDate.of(2026, 6, 1));
        when(documenti.findAllByOrderByDataDocumentoDescIdDesc()).thenReturn(List.of(documento));
        when(primeNote.findAllByOrderByDataRegistrazioneDescIdDesc()).thenReturn(List.of());

        var risultato = service.elenco();

        assertNull(risultato.get(0).dataScadenza());
        assertNull(risultato.get(0).totaleDocumento());
        assertNull(risultato.get(0).primaNotaId());
        assertFalse(risultato.get(0).residuoCerto());
    }
}
