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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CampioneT3ServiceRegressionTest {
    private static final LocalDate DAL=LocalDate.of(2026,7,1);
    private static final LocalDate AL=LocalDate.of(2026,9,30);
    private final ObjectMapper mapper=new ObjectMapper();

    private DocumentoAmministrativo doc(long id,String snapshot,String description,String tax,String total) {
        DocumentoAmministrativo d=new DocumentoAmministrativo();
        d.setId(id);d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        d.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
        d.setNumeroDocumento("ANON-"+id);d.setDataDocumento(LocalDate.of(2026,7,15));
        d.setImposta(new BigDecimal(tax));d.setTotale(new BigDecimal(total));
        d.setDescrizione(description);d.setDatiEstratti(snapshot);return d;
    }

    private Auto stock(long id,String plate,String vin) {
        Auto a=new Auto();a.setId(id);a.setMarca("VEICOLO");a.setModello("STOCK");
        a.setTarga(plate);a.setNumeroTelaio(vin);a.setStato(Auto.StatoAuto.Disponibile);return a;
    }

    private CampioneT3Service service(DocumentoAmministrativoRepository docs,AutoRepository autos) {
        return new CampioneT3Service(docs,autos,mock(MovimentoRepository.class),mapper,
            mock(EsempioApprendimentoIvaRepository.class));
    }

    private void stubDocuments(DocumentoAmministrativoRepository docs,List<DocumentoAmministrativo> candidates) {
        when(docs.findAllByDataDocumentoBetweenAndStatoNotOrderByDataDocumentoAscIdAsc(
            DAL,AL,DocumentoAmministrativo.Stato.ARCHIVIATO)).thenReturn(candidates);
        for(DocumentoAmministrativo d:candidates)when(docs.findById(d.getId())).thenReturn(Optional.of(d));
    }

    @Test
    void campioneAnonimizzatoDaEvidenzeRiconciliaCreditoMargineEDettaglioCanonico() {
        DocumentoAmministrativo ordinary=doc(1,
            "{\"riepiloghiIva\":[{\"aliquotaIva\":\"22.00\",\"imponibile\":\"1582.45\",\"imposta\":\"348.14\"},{\"AliquotaIVA\":\"22.000\",\"ImponibileImporto\":\"1582.450\",\"Imposta\":\"348.140\",\"Natura\":\"DA_VERIFICARE\"}],"
                +"\"campiDocumento\":{\"datiBeniServiziCompleti\":{\"DatiRiepilogo\":[{\"AliquotaIVA\":\"22.000\",\"ImponibileImporto\":\"1582.450\",\"Imposta\":\"348.140\",\"Natura\":\"NON_ESPOSTA\"}]}}}",
            "Acquisto materiale stampante e toner","348.14","1900.00");
        DocumentoAmministrativo practiceBuy=doc(2,
            "{\"targa\":\"TEST001\",\"intestatario\":\"M&C AUTO S.N.C.\",\"riepiloghiIva\":[{\"aliquotaIva\":\"22.00\",\"imponibile\":\"20.73\",\"imposta\":\"4.56\"}],"
                +"\"xmlCompleto\":{\"DatiRiepilogo\":[{\"AliquotaIVA\":\"22\",\"ImponibileImporto\":\"20.730\",\"Imposta\":\"4.560\",\"Natura\":\"NON_ESPOSTA\"}]}}",
            "Pratica acquisto trasferimento proprietà intestatario M&C AUTO S.N.C.","4.56","25.29");
        DocumentoAmministrativo practiceSell=doc(3,
            "{\"targa\":\"TEST002\",\"intestatario\":\"Cliente Test\",\"cedentePrestatore\":{\"partitaIva\":\"02774460204\",\"denominazione\":\"M&C AUTO S.N.C.\"},"
                +"\"riepiloghiIva\":[{\"aliquotaIva\":\"22.00\",\"imponibile\":\"37.55\",\"imposta\":\"8.26\"}],"
                +"\"snapshotAlternativo\":{\"DatiRiepilogo\":[{\"AliquotaIVA\":\"22.000\",\"ImponibileImporto\":\"37.550\",\"Imposta\":\"8.260\",\"Natura\":\"NON_ESPOSTA\"}]}}",
            "Pratica vendita trasferimento proprietà","8.26","45.81");
        DocumentoAmministrativo fuel=doc(4,
            "{\"riepiloghiIva\":[{\"aliquotaIva\":\"22.00\",\"imponibile\":\"288.55\",\"imposta\":\"63.48\"}],"
                +"\"xmlCompleto\":{\"DatiRiepilogo\":[{\"AliquotaIVA\":\"22.0\",\"ImponibileImporto\":\"288.550\",\"Imposta\":\"63.480\",\"Natura\":\"NON_ESPOSTA\"}]}}",
            "Carburante gasolio per veicoli","63.48","352.03");
        DocumentoAmministrativo n5=doc(5,
            "{\"riepiloghiIva\":[{\"natura\":\"N5.1\",\"aliquotaIva\":\"0.00\",\"imponibile\":\"3600.00\",\"imposta\":\"0.00\"}],"
                +"\"xmlCompleto\":{\"DatiRiepilogo\":[{\"Natura\":\"N5.1\",\"AliquotaIVA\":\"0.000\",\"ImponibileImporto\":\"3600.000\",\"Imposta\":\"0.000\"}]}}",
            "Acquisto veicolo usato","0.00","3600.00");
        DocumentoAmministrativo repair=doc(6,"{\"targa\":\"TEST003\"}",
            "Riparazione veicolo e manodopera officina","55.00","55.00");
        DocumentoAmministrativo zero1=doc(7,"{}","Acquisto toner stampante","0.00","0.00");
        DocumentoAmministrativo zero2=doc(8,"{}","Acquisto toner stampante","0.00","0.00");
        List<DocumentoAmministrativo> candidates=new ArrayList<>(List.of(
            ordinary,practiceBuy,practiceSell,fuel,n5,repair,zero1,zero2));
        for(long id=9;id<=37;id++)candidates.add(doc(id,"{}","Documento non selezionato","0.00","0.00"));

        DocumentoAmministrativoRepository docs=mock(DocumentoAmministrativoRepository.class);
        stubDocuments(docs,candidates);
        AutoRepository autos=mock(AutoRepository.class);
        when(autos.findByTargaIgnoreCase("TEST001")).thenReturn(Optional.of(stock(101,"TEST001",null)));
        when(autos.findByTargaIgnoreCase("TEST002")).thenReturn(Optional.of(stock(102,"TEST002",null)));
        when(autos.findByTargaIgnoreCase("TEST003")).thenReturn(Optional.of(stock(103,"TEST003",null)));

        Map<String,Object> preview=service(docs,autos).anteprimaAggregata(
            List.of(1L,2L,3L,4L,5L,6L,7L,8L),DAL,AL);

        assertEquals("2026-12-27.25",preview.get("versioneEndpoint"));
        assertEquals("2026-12-27.25",preview.get("versioneContratto"));
        assertEquals("2026-12-27.25",preview.get("versioneGate"));
        assertEquals(new BigDecimal("348.14"),preview.get("creditoOrdinarioStimato"));
        assertEquals(new BigDecimal("71.74"),preview.get("creditoSospesoStimato"));
        assertEquals(new BigDecimal("0.00"),preview.get("ivaDaVerificareStimata"));
        assertEquals(new BigDecimal("419.88"),preview.get("totaleIvaRiconciliato"));
        assertEquals(new BigDecimal("55.00"),preview.get("margineLordoRiparazioniStimato"));
        assertEquals(new BigDecimal("4.56"),preview.get("margineLordoPraticheAcquistoStimato"));
        assertEquals(new BigDecimal("59.56"),preview.get("margineLordoComponentiStimato"));
        assertEquals(new BigDecimal("479.44"),preview.get("impostaDichiarataDocumenti"));
        assertEquals(new BigDecimal("419.88"),preview.get("impostaDichiarataIvaRiconciliata"));
        assertEquals(5,preview.get("riepiloghiIvaCanonici"));
        assertEquals(5,preview.get("componentiFiscali").getClass().cast(preview.get("componentiFiscali")) instanceof List<?> list ? list.size() : -1);
        assertEquals(5,preview.get("riepiloghiDocumento"));
        assertEquals(5,((List<?>)preview.get("dettaglioIva")).size());
        assertEquals(5L,preview.get("righeDettaglioRiepiloghi"));
        assertEquals(true,preview.get("conteggiDettaglioCoerenti"));
        assertEquals(0,preview.get("documentiDaVerificare"));
        assertEquals(true,preview.get("quadraturaCampione"));
        assertEquals(new BigDecimal("0.00"),preview.get("differenzaQuadraturaCampione"));
        assertEquals("STIMA_PROPOSTA_NON_CONFERMATA",preview.get("statoStima"));
        assertEquals(false,preview.get("applicato"));
        assertEquals(true,preview.get("nessunaValidazioneFiscale"));
        assertEquals(true,preview.get("nessunaLiquidazione"));
        assertEquals(8,((List<?>)preview.get("dettaglioDocumenti")).size());
        assertEquals(5,((List<?>)preview.get("dettaglioIva")).size());
        assertTrue(((List<?>)preview.get("dettaglioIva")).stream().anyMatch(row->
            "MARGINE_LORDO_PROPOSTO".equals(((Map<?,?>)row).get("proposta"))
                &&"PRATICA_ACQUISTO_PROPOSTA".equals(((Map<?,?>)row).get("contestoEconomico"))));
        assertEquals("MARGINE_LORDO_PROPOSTO",preview.get("statoMargine"));
        assertEquals(new BigDecimal("59.56"),preview.get("margineLordoProposto"));
        assertTrue(preview.get("condizioneMargine").toString().contains("regime IVA"));
        List<?> documentiDettaglio=(List<?>)preview.get("dettaglioDocumenti");
        assertTrue(documentiDettaglio.stream().anyMatch(row->"PRATICA_VENDITA".equals(((Map<?,?>)row).get("contestoEconomico"))));
        assertTrue(documentiDettaglio.stream().anyMatch(row->"PRATICA_ACQUISTO_PROPOSTA".equals(((Map<?,?>)row).get("contestoEconomico"))));
        Map<String,Object> dettaglioVeicolo=service(docs,autos).dettaglio(2L);
        Map<?,?> suggerimento=(Map<?,?>)dettaglioVeicolo.get("suggerimentoVeicolo");
        Map<?,?> veicolo=(Map<?,?>)((List<?>)suggerimento.get("candidati")).get(0);
        assertEquals("NON_CLASSIFICATO_DA_CONFERMARE",veicolo.get("regimeIva"));
        assertEquals(false,veicolo.get("regimeIvaConfermato"));
    }

    @Test
    void senzaEvidenzaDiVeicoloLaPraticaRestaDaVerificare() {
        DocumentoAmministrativo practice=doc(41,
            "{\"riepiloghiIva\":[{\"aliquotaIva\":\"22\",\"imponibile\":\"20.73\",\"imposta\":\"4.56\"}]}",
            "Pratica acquisto","4.56","25.29");
        List<DocumentoAmministrativo> candidates=new ArrayList<>(List.of(practice));
        for(long id=42;id<=48;id++)candidates.add(doc(id,"{}","Acquisto toner stampante","0.00","0.00"));
        DocumentoAmministrativoRepository docs=mock(DocumentoAmministrativoRepository.class);
        stubDocuments(docs,candidates);
        Map<String,Object> preview=service(docs,mock(AutoRepository.class)).anteprimaAggregata(
            List.of(41L,42L,43L,44L,45L,46L,47L,48L),DAL,AL);
        assertEquals(new BigDecimal("0.00"),preview.get("creditoOrdinarioStimato"));
        assertEquals(new BigDecimal("4.56"),preview.get("ivaDaVerificareStimata"));
        assertTrue(((List<?>)preview.get("dettaglioIva")).stream().anyMatch(row->
            "DA_VERIFICARE".equals(((Map<?,?>)row).get("proposta"))));
    }

    @Test
    void collegamentoVeicoloNonUnivocoNonAttivaIlMargine() {
        DocumentoAmministrativo practice=doc(51,
            "{\"targa\":\"TEST051\",\"vin\":\"VIN051\",\"riepiloghiIva\":[{\"aliquotaIva\":\"22\",\"imponibile\":\"20.73\",\"imposta\":\"4.56\"}]}",
            "Pratica acquisto trasferimento proprietà","4.56","25.29");
        List<DocumentoAmministrativo> candidates=new ArrayList<>(List.of(practice));
        for(long id=52;id<=58;id++)candidates.add(doc(id,"{}","Acquisto toner stampante","0.00","0.00"));
        DocumentoAmministrativoRepository docs=mock(DocumentoAmministrativoRepository.class);
        stubDocuments(docs,candidates);
        AutoRepository autos=mock(AutoRepository.class);
        when(autos.findByTargaIgnoreCase("TEST051")).thenReturn(Optional.of(stock(151,"TEST051",null)));
        when(autos.findByNumeroTelaioIgnoreCase("VIN051")).thenReturn(Optional.of(stock(152,"OTHER", "VIN051")));
        Map<String,Object> preview=service(docs,autos).anteprimaAggregata(
            List.of(51L,52L,53L,54L,55L,56L,57L,58L),DAL,AL);
        assertEquals(new BigDecimal("0.00"),preview.get("creditoOrdinarioStimato"));
        assertEquals(new BigDecimal("4.56"),preview.get("ivaDaVerificareStimata"));
        assertEquals(new BigDecimal("0.00"),preview.get("margineLordoPraticheAcquistoStimato"));
    }

    @Test
    void riepiloghiConStessaChiaveMaImportiDiscordantiSonoDaVerificare() {
        DocumentoAmministrativo conflicting=doc(71,
            "{\"riepiloghiIva\":[{\"aliquotaIva\":\"22\",\"imponibile\":\"20.73\",\"imposta\":\"4.56\"},"
                +"{\"AliquotaIVA\":\"22.00\",\"ImponibileImporto\":\"30.00\",\"Imposta\":\"6.60\"}]}",
            "Acquisto materiale stampante e toner","4.56","25.29");
        List<DocumentoAmministrativo> candidates=new ArrayList<>(List.of(conflicting));
        for(long id=72;id<=78;id++)candidates.add(doc(id,"{}","Acquisto toner stampante","0.00","0.00"));
        DocumentoAmministrativoRepository docs=mock(DocumentoAmministrativoRepository.class);
        stubDocuments(docs,candidates);
        Map<String,Object> preview=service(docs,mock(AutoRepository.class)).anteprimaAggregata(
            List.of(71L,72L,73L,74L,75L,76L,77L,78L),DAL,AL);
        assertEquals(new BigDecimal("0.00"),preview.get("creditoOrdinarioStimato"));
        assertEquals(new BigDecimal("4.56"),preview.get("ivaDaVerificareStimata"));
        assertEquals(1,preview.get("documentiDaVerificare"));
        assertEquals(1,preview.get("riepiloghiIvaCanonici"));
    }

    @Test
    void deduplicaVariantiXmlEUsaRuoloDellePartiPerLaDirezione() {
        String snapshot="{\"campiDocumento\":{\"datiBeniServiziCompleti\":{\"DettaglioLinee\":["
            +"{\"NumeroLinea\":\"1\",\"Descrizione\":\"Fiat Doblò\",\"PrezzoTotale\":\"3600.00\"},"
            +"{\"numeroLinea\":\"1\",\"descrizione\":\"FIAT DOBLO\",\"PrezzoTotale\":\"3600.000\"}] }},"
            +"\"cedentePrestatore\":{\"partitaIva\":\"11111111111\",\"denominazione\":\"Fornitore\"},"
            +"\"cessionarioCommittente\":{\"partitaIva\":\"02774460204\",\"denominazione\":\"M&C AUTO S.N.C.\"}}";
        DocumentoAmministrativo d=doc(61,snapshot,"Acquisto veicolo","0.00","3600.00");
        DocumentoAmministrativoRepository docs=mock(DocumentoAmministrativoRepository.class);
        when(docs.findById(61L)).thenReturn(Optional.of(d));
        Map<String,Object> detail=service(docs,mock(AutoRepository.class)).dettaglio(61L);
        assertEquals(1,((List<?>)detail.get("righeXml")).size());
        assertEquals("ACQUISTO",detail.get("ruoloPraticaSuggerito"));
    }

    @Test
    void intestatarioIgnotoENonRegimeMargineRestanoDaVerificare() {
        DocumentoAmministrativo unknownHolder=doc(81,
            "{\\"targa\\":\\"TEST081\\",\\"riepiloghiIva\\":[{\\"aliquotaIva\\":\\"22\\",\\"imponibile\\":\\"20.73\\",\\"imposta\\":\\"4.56\\"}]}",
            "Pratica acquisto trasferimento proprietà","4.56","25.29");
        DocumentoAmministrativo ordinaryRegime=doc(82,
            "{\\"targa\\":\\"TEST082\\",\\"regimeIvaVeicolo\\":\\"ORDINARIO\\",\\"regimeIvaConfermato\\":true,\\"riepiloghiIva\\":[{\\"aliquotaIva\\":\\"22\\",\\"imponibile\\":\\"250.00\\",\\"imposta\\":\\"55.00\\"}]}",
            "Riparazione veicolo e manodopera officina","55.00","305.00");
        List<DocumentoAmministrativo> candidates=new ArrayList<>(List.of(unknownHolder,ordinaryRegime));
        for(long id=83;id<=88;id++)candidates.add(doc(id,"{}","Acquisto toner stampante","0.00","0.00"));
        DocumentoAmministrativoRepository docs=mock(DocumentoAmministrativoRepository.class);
        stubDocuments(docs,candidates);
        AutoRepository autos=mock(AutoRepository.class);
        when(autos.findByTargaIgnoreCase("TEST081")).thenReturn(Optional.of(stock(181,"TEST081",null)));
        when(autos.findByTargaIgnoreCase("TEST082")).thenReturn(Optional.of(stock(182,"TEST082",null)));
        Map<String,Object> preview=service(docs,autos).anteprimaAggregata(
            List.of(81L,82L,83L,84L,85L,86L,87L,88L),DAL,AL);
        assertEquals(new BigDecimal("0.00"),preview.get("margineLordoComponentiStimato"));
        assertEquals(new BigDecimal("59.56"),preview.get("margineLordoProposto"));
        assertTrue(((List<?>)preview.get("dettaglioDocumenti")).stream().anyMatch(row->
            "ALTRO".equals(((Map<?,?>)row).get("contestoEconomico"))));
        assertEquals(new BigDecimal("59.56"),preview.get("margineLordoProposto"));
        assertTrue(((List<?>)preview.get("dettaglioIva")).stream().anyMatch(row->
            "DA_VERIFICARE".equals(((Map<?,?>)row).get("proposta"))));
    }

    @Test
    void rifiutaCampioneConMenoDiOttoIDDuplicatiOFuoriPeriodo() {
        DocumentoAmministrativoRepository docs=mock(DocumentoAmministrativoRepository.class);
        CampioneT3Service service=service(docs,mock(AutoRepository.class));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
            ()->service.anteprimaAggregata(List.of(1L,2L,3L,4L,5L,6L,7L),DAL,AL));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
            ()->service.anteprimaAggregata(List.of(1L,2L,3L,4L,5L,6L,7L,7L),DAL,AL));
    }
}
