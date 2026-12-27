package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.iva.repository.EsempioApprendimentoIvaRepository;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.model.Movimento;
import com.example.gestionale_auto.repository.AutoRepository;
import com.example.gestionale_auto.repository.MovimentoRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CampioneT3ServiceRegressionTest {
    private final ObjectMapper mapper=new ObjectMapper();

    private DocumentoAmministrativo doc(long id,String snapshot,BigDecimal iva,BigDecimal totale) {
        DocumentoAmministrativo d=new DocumentoAmministrativo();
        d.setId(id);d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        d.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
        d.setNumeroDocumento("T3-REG-"+id);d.setDataDocumento(LocalDate.of(2026,7,15));
        d.setImposta(iva);d.setTotale(totale);d.setDescrizione("Fattura fornitore - vendita veicolo");
        d.setDatiEstratti(snapshot);return d;
    }

    private CampioneT3Service service(DocumentoAmministrativoRepository docs,AutoRepository autos,MovimentoRepository moves) {
        return new CampioneT3Service(docs,autos,moves,mapper,mock(EsempioApprendimentoIvaRepository.class));
    }

    @Test
    void deduplicaCopieDelleRigheXmlSenzaPerdereRigheDistinteEUsaDirezioneParti() {
        String row1="{\"NumeroLinea\":\"1\",\"Descrizione\":\"Fiat Doblò\",\"PrezzoTotale\":\"3600.00\",\"AliquotaIVA\":\"0.00\",\"Natura\":\"N5\"}";
        String row2="{\"NumeroLinea\":\"2\",\"Descrizione\":\"Componente aggiuntivo\",\"PrezzoTotale\":\"50.00\",\"AliquotaIVA\":\"22.00\"}";
        String snapshot="{\"campiDocumento\":{\"datiBeniServiziCompleti\":{\"DettaglioLinee\":["+row1+","+row2+"]},"
            +"\"xmlCompleto\":{\"FatturaElettronicaBody\":{\"DatiBeniServizi\":{\"DettaglioLinee\":["+row1+","+row2+"]}}}},"
            +"\"cedentePrestatore\":{\"partitaIva\":\"11111111111\",\"denominazione\":\"Fornitore Vendita Auto\"},"
            +"\"cessionarioCommittente\":{\"partitaIva\":\"02774460204\",\"denominazione\":\"M&C AUTO S.N.C.\"}}";
        DocumentoAmministrativo d=doc(1,snapshot,new BigDecimal("0.00"),new BigDecimal("3600.00"));
        DocumentoAmministrativoRepository docs=mock(DocumentoAmministrativoRepository.class);
        when(docs.findById(1L)).thenReturn(Optional.of(d));
        Map<String,Object> detail=service(docs,mock(AutoRepository.class),mock(MovimentoRepository.class)).dettaglio(1L);

        List<?> rows=(List<?>)detail.get("righeXml");
        assertEquals(2,rows.size(),"le copie duplicate vanno eliminate ma le due righe reali restano");
        assertEquals("ACQUISTO",detail.get("ruoloPraticaSuggerito"),
            "il ruolo deriva da M&C cessionario e direzione, non dalla parola VENDITA del fornitore");
    }

    @Test
    void separaIvaOrdinariaEN5EContaDocumentiDaVerificare() {
        DocumentoAmministrativo ordinary=doc(11,"{\"riepiloghiIva\":[{\"natura\":\"N4\",\"aliquotaIva\":\"22.00\",\"imponibile\":\"1582.45\",\"imposta\":\"348.14\"}],\"campiDocumento\":{\"datiBeniServiziCompleti\":{\"DatiRiepilogo\":[{\"Natura\":\"N4\",\"AliquotaIVA\":\"22.00\",\"ImponibileImporto\":\"1582.450\",\"Imposta\":\"348.140\"}]}}}",new BigDecimal("348.14"),new BigDecimal("1900.00"));
        DocumentoAmministrativo n5=doc(12,"{\"riepiloghiIva\":[{\"natura\":\"N5.1\",\"aliquotaIva\":\"0.00\",\"imponibile\":\"325.00\",\"imposta\":\"71.74\"}]}",new BigDecimal("71.74"),new BigDecimal("3600.00"));
        DocumentoAmministrativo unknown=doc(13,"{\"avvisi\":[\"Dati riepilogo incompleti\"]}",BigDecimal.ZERO,new BigDecimal("100.00"));
        DocumentoAmministrativoRepository docs=mock(DocumentoAmministrativoRepository.class);
        when(docs.findById(11L)).thenReturn(Optional.of(ordinary));
        when(docs.findById(12L)).thenReturn(Optional.of(n5));
        when(docs.findById(13L)).thenReturn(Optional.of(unknown));

        Map<String,Object> preview=service(docs,mock(AutoRepository.class),mock(MovimentoRepository.class))
            .anteprimaAggregata(List.of(11L,12L,13L));

        assertEquals(new BigDecimal("348.14"),preview.get("creditoOrdinarioStimato"));
        assertEquals(new BigDecimal("71.74"),preview.get("creditoSospesoStimato"));
        assertTrue(((Number)preview.get("documentiDaVerificare")).intValue()>0);
        assertEquals(false,preview.get("applicato"));
        assertEquals("STIMA_NON_FISCALE",preview.get("natura"));
    }

    @Test
    void riconciliaCostoFatturaConMovimentiVeicoloEMostraScartoCento() {
        DocumentoAmministrativo d=doc(21,"{\"targa\":\"AA123AA\",\"riepiloghiIva\":[{\"natura\":\"N5\",\"imposta\":\"0.00\"}]}",BigDecimal.ZERO,new BigDecimal("3600.00"));
        DocumentoAmministrativoRepository docs=mock(DocumentoAmministrativoRepository.class);
        when(docs.findById(21L)).thenReturn(Optional.of(d));
        Auto vehicle=new Auto();vehicle.setId(77L);vehicle.setMarca("FIAT");vehicle.setModello("Doblò");
        vehicle.setTarga("AA123AA");vehicle.setDataAcquisto(LocalDate.of(2026,7,1));vehicle.setStato(Auto.StatoAuto.Disponibile);
        AutoRepository autos=mock(AutoRepository.class);
        when(autos.findByTargaIgnoreCase("AA123AA")).thenReturn(Optional.of(vehicle));
        when(autos.findById(77L)).thenReturn(Optional.of(vehicle));
        Movimento cost=new Movimento(77L,"AA123AA",Movimento.TipoMovimento.Costo,"ACQUISTO","Costo veicolo",
            LocalDate.of(2026,7,1),new BigDecimal("3500.00"));
        MovimentoRepository moves=mock(MovimentoRepository.class);
        when(moves.findByVeicoloIdAndTipo(77L,Movimento.TipoMovimento.Costo)).thenReturn(List.of(cost));

        Map<String,Object> preview=service(docs,autos,moves).anteprima(21L,77L,"ACQUISTO",false,false);
        Map<?,?> reconciliation=(Map<?,?>)preview.get("riconciliazione");
        assertEquals(new BigDecimal("3600.00"),reconciliation.get("costoFattura"));
        assertEquals("3500.00",reconciliation.get("costoMovimenti"));
        assertEquals("100.00",reconciliation.get("scarto"));
        assertEquals("DA_RICONCILIARE",reconciliation.get("stato"));
        assertEquals("SCARTO",reconciliation.get("esito"));
    }
}
