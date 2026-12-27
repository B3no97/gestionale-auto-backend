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
        String row1Variant="{\"numeroLinea\":\"1\",\"descrizione\":\"FIAT DOBLÒ\",\"prezzoTotale\":\"3600.000\",\"aliquotaIva\":\"0\",\"natura\":\"N5\"}";
        String row2="{\"NumeroLinea\":\"2\",\"Descrizione\":\"Componente aggiuntivo\",\"PrezzoTotale\":\"50.00\",\"AliquotaIVA\":\"22.00\"}";
        String snapshot="{\"campiDocumento\":{\"datiBeniServiziCompleti\":{\"DettaglioLinee\":["+row1+","+row2+"]},"
            +"\"xmlCompleto\":{\"FatturaElettronicaBody\":{\"DatiBeniServizi\":{\"DettaglioLinee\":["+row1Variant+","+row2+"]}}}},"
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
    void fixtureAnonimizzataQ3DeduplicaVariantiEScomponeLeProposteSenzaApplicareFisco() {
        DocumentoAmministrativo ordinary=doc(11,
            "{\"riepiloghiIva\":[{\"aliquotaIva\":\"22.00\",\"imponibile\":\"1582.45\",\"imposta\":\"348.14\"},{\"AliquotaIVA\":\"22.000\",\"ImponibileImporto\":\"1582.450\",\"Imposta\":\"348.140\",\"Natura\":\"DA_VERIFICARE\",\"EsigibilitaIVA\":\"S\"}],"
            +"\"campiDocumento\":{\"datiBeniServiziCompleti\":{\"DatiRiepilogo\":[{\"AliquotaIVA\":\"22.000\",\"ImponibileImporto\":\"1582.450\",\"Imposta\":\"348.140\",\"Natura\":\"NON_ESPOSTA\"}]}}}",
            new BigDecimal("348.14"),new BigDecimal("1900.00"));
        DocumentoAmministrativo praticaAcquisto=doc(12,
            "{\"margineLordoPraticaAcquisto\":\"4.56\",\"riepiloghiIva\":[{\"aliquotaIva\":\"22.00\",\"imponibile\":\"20.73\",\"imposta\":\"4.56\"}],"
            +"\"xmlCompleto\":{\"DatiRiepilogo\":[{\"AliquotaIVA\":\"22\",\"ImponibileImporto\":\"20.730\",\"Imposta\":\"4.560\",\"Natura\":\"NON_ESPOSTA\"}]}}",
            new BigDecimal("4.56"),new BigDecimal("25.29"));
        praticaAcquisto.setDescrizione("Pratica acquisto");
        DocumentoAmministrativo praticaVendita=doc(13,
            "{\"riepiloghiIva\":[{\"aliquotaIva\":\"22.00\",\"imponibile\":\"37.55\",\"imposta\":\"8.26\"}],"
            +"\"snapshotAlternativo\":{\"DatiRiepilogo\":[{\"AliquotaIVA\":\"22.000\",\"ImponibileImporto\":\"37.550\",\"Imposta\":\"8.260\",\"Natura\":\"NON_ESPOSTA\"}]}}",
            new BigDecimal("8.26"),new BigDecimal("45.81"));
        praticaVendita.setDescrizione("Pratica vendita");
        DocumentoAmministrativo carburante=doc(14,
            "{\"riepiloghiIva\":[{\"aliquotaIva\":\"22.00\",\"imponibile\":\"288.55\",\"imposta\":\"63.48\"}],"
            +"\"xmlCompleto\":{\"DatiRiepilogo\":[{\"AliquotaIVA\":\"22.0\",\"ImponibileImporto\":\"288.550\",\"Imposta\":\"63.480\",\"Natura\":\"NON_ESPOSTA\"}]}}",
            new BigDecimal("63.48"),new BigDecimal("352.03"));
        carburante.setDescrizione("Carburante");
        DocumentoAmministrativo n5=doc(15,
            "{\"riepiloghiIva\":[{\"natura\":\"N5.1\",\"aliquotaIva\":\"0.00\",\"imponibile\":\"3600.00\",\"imposta\":\"0.00\"}],"
            +"\"xmlCompleto\":{\"DatiRiepilogo\":[{\"Natura\":\"N5.1\",\"AliquotaIVA\":\"0.000\",\"ImponibileImporto\":\"3600.000\",\"Imposta\":\"0.000\"}]}}",
            new BigDecimal("0.00"),new BigDecimal("3600.00"));
        DocumentoAmministrativo riparazione=doc(16,"{\"margineLordoRiparazione\":\"55.00\"}",
            new BigDecimal("0.00"),new BigDecimal("55.00"));
        riparazione.setDescrizione("Riparazione veicolo — margine lordo sintetico");
        DocumentoAmministrativo zero1=doc(17,"{}",new BigDecimal("0.00"),new BigDecimal("0.00"));
        DocumentoAmministrativo zero2=doc(18,"{}",new BigDecimal("0.00"),new BigDecimal("0.00"));

        List<DocumentoAmministrativo> candidates=new java.util.ArrayList<>(
            List.of(ordinary,praticaAcquisto,praticaVendita,carburante,n5,riparazione,zero1,zero2));
        for(long id=19;id<=47;id++)candidates.add(doc(id,"{}",BigDecimal.ZERO,BigDecimal.ZERO));
        DocumentoAmministrativoRepository docs=mock(DocumentoAmministrativoRepository.class);
        when(docs.findAllByDataDocumentoBetweenAndStatoNotOrderByDataDocumentoAscIdAsc(
            LocalDate.of(2026,7,1),LocalDate.of(2026,9,30),DocumentoAmministrativo.Stato.ARCHIVIATO)).thenReturn(candidates);
        for(DocumentoAmministrativo d:candidates)when(docs.findById(d.getId())).thenReturn(Optional.of(d));

        Map<String,Object> preview=service(docs,mock(AutoRepository.class),mock(MovimentoRepository.class))
            .anteprimaAggregata(List.of(11L,12L,13L,14L,15L,16L,17L,18L),
                LocalDate.of(2026,7,1),LocalDate.of(2026,9,30));

        assertEquals(37,preview.get("candidatiDisponibili"));
        assertEquals(8,preview.get("documentiSelezionati"));
        assertEquals("2026-12-27.22",preview.get("versioneEndpoint"));
        assertEquals("2026-12-27.22",preview.get("versioneContratto"));
        assertEquals("2026-12-27.22",preview.get("versioneGate"));
        assertEquals(new BigDecimal("348.14"),preview.get("creditoOrdinarioStimato"));
        assertEquals(new BigDecimal("71.74"),preview.get("creditoSospesoStimato"));
        assertEquals(new BigDecimal("0.00"),preview.get("ivaDaVerificareStimata"));
        assertEquals(new BigDecimal("419.88"),preview.get("totaleIvaRiconciliato"));
        assertEquals(new BigDecimal("55.00"),preview.get("margineLordoRiparazioniStimato"));
        assertEquals(new BigDecimal("4.56"),preview.get("margineLordoPraticheAcquistoStimato"));
        assertEquals(new BigDecimal("59.56"),preview.get("margineLordoComponentiStimato"));
        List<?> margini=(List<?>)preview.get("dettaglioMargini");
        assertEquals(2,margini.size());
        assertTrue(margini.stream().anyMatch(row->"PRATICA_ACQUISTO".equals(((Map<?,?>)row).get("componente"))
            &&new BigDecimal("4.56").equals(((Map<?,?>)row).get("importo"))));
        assertEquals(new BigDecimal("419.88"),preview.get("impostaDichiarataIvaRiconciliata"));
        assertEquals(new BigDecimal("424.44"),preview.get("impostaDichiarataDocumenti"));
        assertEquals(true,preview.get("quadraturaCampione"));
        assertEquals(new BigDecimal("0.00"),preview.get("differenzaQuadraturaCampione"));
        assertEquals(0,preview.get("documentiDaVerificare"));
        assertEquals(5,preview.get("riepiloghiIvaAnalizzati"),"la fonte canonica esclude le copie annidate e le varianti di stato");
        assertEquals(5L,preview.get("righeDettaglioRiepiloghi"));
        assertEquals(true,preview.get("conteggiDettaglioCoerenti"));
        assertEquals(true,preview.get("classificazioneDisgiunta"));
        assertEquals("STIMA_PROPOSTA_NON_CONFERMATA",preview.get("statoStima"));
        assertEquals("STIMA_PROPOSTA_NON_CONFERMATA",preview.get("natura"));
        assertEquals(false,preview.get("applicato"));
        assertEquals(true,preview.get("nessunaValidazioneFiscale"));
        assertEquals(8,((List<?>)preview.get("dettaglioDocumenti")).size());
        assertEquals(5L,((List<?>)preview.get("dettaglioIva")).stream()
            .map(row->((Map<?,?>)row).get("documentoId")).distinct().count());
        assertTrue(((List<?>)preview.get("dettaglioIva")).stream().anyMatch(row->
            "MARGINE_LORDO".equals(((Map<?,?>)row).get("proposta"))
                &&"PRATICA_ACQUISTO".equals(((Map<?,?>)row).get("contestoEconomico"))));
    }

    @Test
    void rifiutaCampioneConMenoDiOttoIDDuplicatiOFuoriPeriodo() {
        DocumentoAmministrativoRepository docs=mock(DocumentoAmministrativoRepository.class);
        CampioneT3Service service=service(docs,mock(AutoRepository.class),mock(MovimentoRepository.class));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
            ()->service.anteprimaAggregata(List.of(1L,2L,3L,4L,5L,6L,7L),LocalDate.of(2026,7,1),LocalDate.of(2026,9,30)));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
            ()->service.anteprimaAggregata(List.of(1L,2L,3L,4L,5L,6L,7L,7L),LocalDate.of(2026,7,1),LocalDate.of(2026,9,30)));
    }

    @Test
    void praticaAcquistoSenzaEvidenzaEsplicitaDelMargineNonVieneClassificataOrdinaria() {
        DocumentoAmministrativo pratica=doc(31,
            "{\"riepiloghiIva\":[{\"aliquotaIva\":\"22\",\"imponibile\":\"20.73\",\"imposta\":\"4.56\"}]}",
            new BigDecimal("4.56"),new BigDecimal("25.29"));
        pratica.setDescrizione("Pratica acquisto");
        List<DocumentoAmministrativo> candidates=new java.util.ArrayList<>();
        candidates.add(pratica);
        for(long id=32;id<=38;id++)candidates.add(doc(id,"{}",BigDecimal.ZERO,BigDecimal.ZERO));
        DocumentoAmministrativoRepository docs=mock(DocumentoAmministrativoRepository.class);
        when(docs.findAllByDataDocumentoBetweenAndStatoNotOrderByDataDocumentoAscIdAsc(
            LocalDate.of(2026,7,1),LocalDate.of(2026,9,30),DocumentoAmministrativo.Stato.ARCHIVIATO)).thenReturn(candidates);
        for(DocumentoAmministrativo d:candidates)when(docs.findById(d.getId())).thenReturn(Optional.of(d));
        Map<String,Object> preview=service(docs,mock(AutoRepository.class),mock(MovimentoRepository.class))
            .anteprimaAggregata(List.of(31L,32L,33L,34L,35L,36L,37L,38L),
                LocalDate.of(2026,7,1),LocalDate.of(2026,9,30));
        assertEquals(new BigDecimal("0.00"),preview.get("creditoOrdinarioStimato"));
        assertEquals(new BigDecimal("4.56"),preview.get("ivaDaVerificareStimata"));
        assertTrue(((List<?>)preview.get("dettaglioIva")).stream().anyMatch(row->
            "DA_VERIFICARE".equals(((Map<?,?>)row).get("proposta"))));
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
