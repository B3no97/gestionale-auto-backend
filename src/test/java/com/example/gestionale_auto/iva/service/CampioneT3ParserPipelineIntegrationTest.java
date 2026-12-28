package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.amministrazione.service.AmministrazioneService;
import com.example.gestionale_auto.amministrazione.service.ImportazioneDocumentoService;
import com.example.gestionale_auto.iva.repository.EsempioApprendimentoIvaRepository;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import com.example.gestionale_auto.repository.MovimentoRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** End-to-end parser -> snapshot importabile -> dettaglio e anteprima aggregata, inclusi i pattern Vei./Pr. legacy. */
class CampioneT3ParserPipelineIntegrationTest {
    private final ObjectMapper mapper=new ObjectMapper();
    private final LocalDate dal=LocalDate.of(2026,7,1), al=LocalDate.of(2026,9,30);

    private DocumentoAmministrativo parsed(long id,String description,String supplier,String customer,
            AnagraficaAmministrativa.Ruolo role,String taxable,String tax,String total,String nature,boolean summary) throws Exception {
        String xml=xml(description,supplier,customer,taxable,tax,total,nature,summary);
        ImportazioneDocumentoService parser=new ImportazioneDocumentoService(mock(AmministrazioneService.class));
        var preview=parser.analizza(new MockMultipartFile("file","anon.xml","application/xml",xml.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        DocumentoAmministrativo d=new DocumentoAmministrativo();
        d.setId(id); d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        d.setStato(DocumentoAmministrativo.Stato.REGISTRATO); d.setNumeroDocumento("ANON-"+id);
        d.setDataDocumento(LocalDate.of(2026,7,15)); d.setDescrizione(description);
        d.setTotale(new BigDecimal(total)); d.setImposta(new BigDecimal(tax));
        d.setDatiEstratti(mapper.writeValueAsString(preview));
        AnagraficaAmministrativa anagrafica=new AnagraficaAmministrativa();
        anagrafica.setDenominazione(supplier); anagrafica.setRuolo(role); d.setAnagrafica(anagrafica);
        return d;
    }

    private String escape(String value) {
        return value.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");
    }

    private String xml(String description,String supplier,String customer,String taxable,String tax,
            String total,String nature,boolean summary) {
        description=escape(description); supplier=escape(supplier); customer=escape(customer);
        nature=nature==null?null:escape(nature);
        String summaryXml=summary?"<DatiRiepilogo><AliquotaIVA>"+(nature==null?"22.00":"0.00")+
            "</AliquotaIVA>"+(nature==null?"":"<Natura>"+nature+"</Natura>")+
            "<ImponibileImporto>"+taxable+"</ImponibileImporto><Imposta>"+tax+"</Imposta></DatiRiepilogo>":"";
        String lineRate=nature==null?"22.00":"0.00";
        return "<FatturaElettronica><FatturaElettronicaHeader>"+
            "<CedentePrestatore><DatiAnagrafici><IdFiscaleIVA><IdPaese>IT</IdPaese><IdCodice>11111111111</IdCodice></IdFiscaleIVA><Anagrafica><Denominazione>"+supplier+"</Denominazione></Anagrafica></DatiAnagrafici></CedentePrestatore>"+
            "<CessionarioCommittente><DatiAnagrafici><IdFiscaleIVA><IdPaese>IT</IdPaese><IdCodice>02774460204</IdCodice></IdFiscaleIVA><Anagrafica><Denominazione>"+customer+"</Denominazione></Anagrafica></DatiAnagrafici></CessionarioCommittente>"+
            "</FatturaElettronicaHeader><FatturaElettronicaBody><DatiGenerali><DatiGeneraliDocumento><TipoDocumento>TD01</TipoDocumento><Divisa>EUR</Divisa><Data>2026-07-15</Data><Numero>ANON</Numero><ImportoTotaleDocumento>"+total+"</ImportoTotaleDocumento></DatiGeneraliDocumento></DatiGenerali>"+
            "<DatiBeniServizi><DettaglioLinee><NumeroLinea>1</NumeroLinea><Descrizione>"+description+" AA123BB</Descrizione><PrezzoUnitario>"+taxable+"</PrezzoUnitario><PrezzoTotale>"+taxable+"</PrezzoTotale><AliquotaIVA>"+lineRate+"</AliquotaIVA>"+(nature==null?"":"<Natura>"+nature+"</Natura>")+"</DettaglioLinee>"+summaryXml+"</DatiBeniServizi></FatturaElettronicaBody></FatturaElettronica>";
    }

    private Auto stock() { Auto a=new Auto(); a.setId(900L); a.setMarca("TEST"); a.setModello("VEICOLO");
        a.setTarga("AA123BB"); a.setStato(Auto.StatoAuto.Disponibile); return a; }

    @Test
    void parserRealeProduceSnapshotIdenticoPerDettaglioEAggregato() throws Exception {
        List<DocumentoAmministrativo> docs=List.of(
            parsed(1,"Toner stampante", "Fornitore toner", "M&C AUTO S.N.C.", AnagraficaAmministrativa.Ruolo.FORNITORE,"1582.45","348.14","1930.59",null,true),
            parsed(2,"Pratica trasferimento proprietà - Veicolo: AA123BB / Pratica n. 457/2026 - Cliente anonimo", "Agenzia pratiche", "M&C AUTO S.N.C.", AnagraficaAmministrativa.Ruolo.FORNITORE,"37.55","8.26","45.81",null,true),
            parsed(3,"Carburante gasolio", "Distributore carburante", "M&C AUTO S.N.C.", AnagraficaAmministrativa.Ruolo.FORNITORE,"288.55","63.48","352.03",null,true),
            parsed(4,"Pratica acquisto trasferimento proprietà - Vei. AA 123-BB Pr.: 403 / 2026 M & C Auto.", "Agenzia pratiche", "M&C AUTO S.N.C.", AnagraficaAmministrativa.Ruolo.FORNITORE,"20.73","4.56","25.29",null,true),
            parsed(5,"Acquisto veicolo usato", "Venditore veicolo", "M&C AUTO S.N.C.", AnagraficaAmministrativa.Ruolo.FORNITORE,"3600.00","0.00","3600.00","N5.1",true),
            parsed(6,"Riparazione veicolo e manodopera", "Officina", "M&C AUTO S.N.C.", AnagraficaAmministrativa.Ruolo.FORNITORE,"250.00","55.00","55.00",null,false),
            parsed(7,"Spese varie", "Fornitore generico", "M&C AUTO S.N.C.", AnagraficaAmministrativa.Ruolo.FORNITORE,"0.00","0.00","0.00",null,false),
            parsed(8,"Spese varie", "Fornitore generico", "M&C AUTO S.N.C.", AnagraficaAmministrativa.Ruolo.FORNITORE,"0.00","0.00","0.00",null,false));
        DocumentoAmministrativoRepository repository=mock(DocumentoAmministrativoRepository.class);
        when(repository.findAllByDataDocumentoBetweenAndStatoNotOrderByDataDocumentoAscIdAsc(dal,al,DocumentoAmministrativo.Stato.ARCHIVIATO)).thenReturn(docs);
        for(DocumentoAmministrativo d:docs)when(repository.findById(d.getId())).thenReturn(Optional.of(d));
        AutoRepository autos=mock(AutoRepository.class); when(autos.findByTargaIgnoreCase("AA123BB")).thenReturn(Optional.of(stock()));
        CampioneT3Service service=new CampioneT3Service(repository,autos,mock(MovimentoRepository.class),mapper,mock(EsempioApprendimentoIvaRepository.class));

        Map<String,Object> saleDetail=service.dettaglio(2L);
        assertEquals("VENDITA",saleDetail.get("ruoloPraticaSuggerito"),
            mapper.writeValueAsString(saleDetail.get("diagnosticaAnteprima")));
        assertEquals("PRATICA_VENDITA",saleDetail.get("classificazioneProposta"));
        assertEquals("MARGINE_LORDO_PROPOSTO",service.dettaglio(4L).get("classificazioneProposta"));
        assertEquals("STIMA_PROPOSTA_NON_CONFERMATA",service.dettaglio(4L).get("statoProposta"));
        assertEquals("MARGINE_LORDO_PROPOSTO",service.dettaglio(6L).get("classificazioneProposta"));
        assertEquals("STIMA_PROPOSTA_NON_CONFERMATA",service.dettaglio(6L).get("statoProposta"));
        Map<?,?> purchaseDiagnostic=(Map<?,?>)service.dettaglio(4L).get("diagnosticaAnteprima");
        assertEquals(1,((Map<?,?>)purchaseDiagnostic.get("descrizioni")).get("righeXml"));
        assertTrue(((List<?>)purchaseDiagnostic.get("condizioni")).contains("REGIME_NON_CLASSIFICATO_DA_CONFERMARE"));
        assertFalse(((List<?>)purchaseDiagnostic.get("motivi")).contains("REGIME_NON_CLASSIFICATO_DA_CONFERMARE"));
        Map<?,?> saleDiagnostic=(Map<?,?>)saleDetail.get("diagnosticaAnteprima");
        assertTrue(((List<?>)((Map<?,?>)saleDiagnostic.get("intestatario")).get("fonti")).contains("PATTERN_VEICOLO_PRATICA"));
        assertTrue(Boolean.TRUE.equals(((Map<?,?>)saleDiagnostic.get("intestatario")).get("patternVeicoloPratica")));
        assertFalse(mapper.writeValueAsString(saleDiagnostic).contains("Cliente anonimo"));
        Map<String,Object> preview=service.anteprimaAggregata(List.of(1L,2L,3L,4L,5L,6L,7L,8L),dal,al);
        assertEquals(new BigDecimal("348.14"),preview.get("creditoOrdinarioStimato"));
        assertEquals(new BigDecimal("71.74"),preview.get("creditoSospesoStimato"));
        assertEquals(new BigDecimal("0.00"),preview.get("ivaDaVerificareStimata"));
        assertEquals(new BigDecimal("419.88"),preview.get("totaleIvaRiconciliato"));
        assertEquals(new BigDecimal("59.56"),preview.get("margineLordoProposto"));
        assertEquals(5,((List<?>)preview.get("componentiFiscali")).size());
        List<?> perDocumento=(List<?>)preview.get("dettaglioDocumenti");
        assertTrue(perDocumento.stream().anyMatch(x->"PRATICA_VENDITA".equals(((Map<?,?>)x).get("classificazioneProposta"))));
        assertTrue(perDocumento.stream().anyMatch(x->"MARGINE_LORDO_PROPOSTO".equals(((Map<?,?>)x).get("classificazioneProposta"))));
        assertEquals(2,perDocumento.stream().filter(x->"MARGINE_LORDO_PROPOSTO".equals(((Map<?,?>)x).get("classificazioneProposta"))).count());
        assertTrue(perDocumento.stream().allMatch(x->((Map<?,?>)x).containsKey("diagnostica")));
        Map<?,?> diagnostic=(Map<?,?>)((Map<?,?>)perDocumento.get(3)).get("diagnostica");
        assertEquals("NON_CLASSIFICATO_DA_CONFERMARE",((Map<?,?>)diagnostic.get("regimeVeicolo")).get("stato"));
    }

    @Test
    void parserFatturaPaTelaioVieneUsatoComeVINNelSuggerimentoVeicolo() throws Exception {
        String vin="WVWZZZ1JZXW000001";
        String xml=xml("Riparazione veicolo", "Officina", "M&C AUTO S.N.C.", "100.00", "22.00", "122.00", null, true)
            .replace(" AA123BB", " "+vin);
        ImportazioneDocumentoService parser=new ImportazioneDocumentoService(mock(AmministrazioneService.class));
        var preview=parser.analizza(new MockMultipartFile("file","vin.xml","application/xml",xml.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertEquals(vin,preview.veicolo().get("telaio"));
        DocumentoAmministrativo d=new DocumentoAmministrativo();
        d.setId(99L); d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        d.setStato(DocumentoAmministrativo.Stato.REGISTRATO); d.setNumeroDocumento("ANON-VIN");
        d.setDataDocumento(LocalDate.of(2026,7,15)); d.setDescrizione("Riparazione veicolo");
        d.setTotale(new BigDecimal("122.00")); d.setImposta(new BigDecimal("22.00"));
        d.setDatiEstratti(mapper.writeValueAsString(preview));
        AnagraficaAmministrativa anagrafica=new AnagraficaAmministrativa();
        anagrafica.setDenominazione("Officina"); anagrafica.setRuolo(AnagraficaAmministrativa.Ruolo.FORNITORE); d.setAnagrafica(anagrafica);
        Auto vehicle=stock(); vehicle.setTarga(null); vehicle.setNumeroTelaio(vin);
        AutoRepository autos=mock(AutoRepository.class); when(autos.findByNumeroTelaioIgnoreCase(vin)).thenReturn(Optional.of(vehicle));
        DocumentoAmministrativoRepository documents=mock(DocumentoAmministrativoRepository.class);
        when(documents.findById(99L)).thenReturn(Optional.of(d));
        CampioneT3Service service=new CampioneT3Service(documents,autos,mock(MovimentoRepository.class),mapper,mock(EsempioApprendimentoIvaRepository.class));
        Map<String,Object> detail=service.dettaglio(99L);
        Map<?,?> diagnostic=(Map<?,?>)detail.get("diagnosticaAnteprima");
        Map<?,?> vehicleEvidence=(Map<?,?>)diagnostic.get("veicolo");
        assertEquals(Boolean.FALSE,vehicleEvidence.get("targaPresente"));
        assertEquals(Boolean.TRUE,vehicleEvidence.get("vinPresente"));
        assertEquals(1,vehicleEvidence.get("candidati"));
        assertEquals(Boolean.TRUE,vehicleEvidence.get("univoco"));
    }

    private void legacySoloXmlCompleto(DocumentoAmministrativo d,boolean spacedPlate,boolean linkedCustomer) throws Exception {
        com.fasterxml.jackson.databind.node.ObjectNode original=(com.fasterxml.jackson.databind.node.ObjectNode)mapper.readTree(d.getDatiEstratti());
        com.fasterxml.jackson.databind.node.ObjectNode legacy=mapper.createObjectNode();
        legacy.set("xmlCompleto",original.path("campiDocumento").path("xmlCompleto").deepCopy());
        if(spacedPlate) {
            String serialized=mapper.writeValueAsString(legacy).replace("AA123BB","AA 123 BB");
            legacy=(com.fasterxml.jackson.databind.node.ObjectNode)mapper.readTree(serialized);
        }
        if(linkedCustomer) {
            com.fasterxml.jackson.databind.node.ObjectNode linked=mapper.createObjectNode();
            linked.put("ruolo","CLIENTE");linked.put("denominazione","Cliente Collegato Anonimo");
            legacy.set("anagraficaCollegata",linked);
        }
        d.setDatiEstratti(mapper.writeValueAsString(legacy));
    }

    @Test
    void snapshotLegacySoloXmlRecuperaVeicoloIntestatarioEAllineaDettaglioAggregato() throws Exception {
        List<DocumentoAmministrativo> docs=List.of(
            parsed(101,"Toner stampante","Fornitore toner","M&C AUTO S.N.C.",AnagraficaAmministrativa.Ruolo.FORNITORE,"1582.45","348.14","1930.59",null,true),
            parsed(102,"Pratica trasferimento proprietà - Veicolo: AA123BB / Pratica n. 457/2026 - Cliente anonimo","Agenzia pratiche","M&C AUTO S.N.C.",AnagraficaAmministrativa.Ruolo.FORNITORE,"37.55","8.26","45.81",null,true),
            parsed(103,"Carburante gasolio","Distributore carburante","M&C AUTO S.N.C.",AnagraficaAmministrativa.Ruolo.FORNITORE,"288.55","63.48","352.03",null,true),
            parsed(104,"Pratica acquisto trasferimento proprietà - Vei. AA 123-BB Pr.: 403 / 2026 M & C Auto.","Agenzia pratiche","M&C AUTO S.N.C.",AnagraficaAmministrativa.Ruolo.FORNITORE,"20.73","4.56","25.29",null,true),
            parsed(105,"Acquisto veicolo usato","Venditore veicolo","M&C AUTO S.N.C.",AnagraficaAmministrativa.Ruolo.FORNITORE,"3600.00","0.00","3600.00","N5.1",true),
            parsed(106,"Riparazione veicolo e manodopera","Officina","M&C AUTO S.N.C.",AnagraficaAmministrativa.Ruolo.FORNITORE,"250.00","55.00","55.00",null,false),
            parsed(107,"Pratica trasferimento proprietà","Agenzia pratiche","M&C AUTO S.N.C.",AnagraficaAmministrativa.Ruolo.FORNITORE,"0.00","0.00","0.00",null,false),
            parsed(108,"Spese varie","Fornitore generico","M&C AUTO S.N.C.",AnagraficaAmministrativa.Ruolo.FORNITORE,"0.00","0.00","0.00",null,false));
        legacySoloXmlCompleto(docs.get(1),true,false);
        legacySoloXmlCompleto(docs.get(3),false,false);
        docs.get(1).setDescrizione(null);
        docs.get(3).setDescrizione(null);
        legacySoloXmlCompleto(docs.get(5),false,false);
        legacySoloXmlCompleto(docs.get(6),false,true);
        DocumentoAmministrativoRepository repository=mock(DocumentoAmministrativoRepository.class);
        when(repository.findAllByDataDocumentoBetweenAndStatoNotOrderByDataDocumentoAscIdAsc(dal,al,DocumentoAmministrativo.Stato.ARCHIVIATO)).thenReturn(docs);
        for(DocumentoAmministrativo d:docs)when(repository.findById(d.getId())).thenReturn(Optional.of(d));
        Auto sold=stock();sold.setStato(Auto.StatoAuto.Venduta);
        AutoRepository autos=mock(AutoRepository.class);
        when(autos.findByTargaIgnoreCase("AA123BB")).thenReturn(Optional.of(sold));
        CampioneT3Service service=new CampioneT3Service(repository,autos,mock(MovimentoRepository.class),mapper,mock(EsempioApprendimentoIvaRepository.class));

        Map<String,Object> sale=service.dettaglio(102L);
        Map<String,Object> purchase=service.dettaglio(104L);
        Map<String,Object> repair=service.dettaglio(106L);
        Map<String,Object> linkedSale=service.dettaglio(107L);
        assertEquals("PRATICA_VENDITA",sale.get("classificazioneProposta"));
        assertEquals(1,((List<?>)sale.get("riepiloghiIva")).size(),mapper.writeValueAsString(sale.get("diagnosticaAnteprima")));
        assertEquals("MARGINE_LORDO_PROPOSTO",purchase.get("classificazioneProposta"));
        assertEquals("MARGINE_LORDO_PROPOSTO",repair.get("classificazioneProposta"));
        assertEquals("PRATICA_VENDITA",linkedSale.get("classificazioneProposta"));
        assertEquals("VENDITA",linkedSale.get("ruoloPraticaSuggerito"));
        Map<?,?> purchaseDiag=(Map<?,?>)purchase.get("diagnosticaAnteprima");
        assertTrue(((Map<?,?>)purchaseDiag.get("veicolo")).get("univoco").equals(Boolean.TRUE));
        assertTrue(((List<?>)((Map<?,?>)purchaseDiag.get("veicolo")).get("targheEstratte")).contains("AA123BB"));
        assertTrue(((List<?>)((Map<?,?>)purchaseDiag.get("intestatario")).get("fonti")).contains("PATTERN_VEICOLO_PRATICA"));
        assertTrue(Boolean.TRUE.equals(((Map<?,?>)purchaseDiag.get("intestatario")).get("patternVeicoloPratica")));
        assertFalse(mapper.writeValueAsString(purchaseDiag).contains("M & C Auto"));
        Map<?,?> repairDiag=(Map<?,?>)repair.get("diagnosticaAnteprima");
        assertTrue(((List<?>)((Map<?,?>)repairDiag.get("veicolo")).get("fonti")).contains("SNAPSHOT_XML_O_LEGACY"));
        assertTrue(((List<?>)repairDiag.get("condizioni")).contains("REGIME_NON_CLASSIFICATO_DA_CONFERMARE"));

        Map<String,Object> aggregate=service.anteprimaAggregata(List.of(101L,102L,103L,104L,105L,106L,107L,108L),dal,al);
        assertEquals(new BigDecimal("348.14"),aggregate.get("creditoOrdinarioStimato"));
        assertEquals(new BigDecimal("71.74"),aggregate.get("creditoSospesoStimato"));
        assertEquals(new BigDecimal("0.00"),aggregate.get("ivaDaVerificareStimata"));
        assertEquals(new BigDecimal("419.88"),aggregate.get("totaleIvaRiconciliato"));
        assertEquals(new BigDecimal("59.56"),aggregate.get("margineLordoProposto"));
        assertEquals(5,((List<?>)aggregate.get("componentiFiscali")).size());
        List<?> perDocumento=(List<?>)aggregate.get("dettaglioDocumenti");
        for(DocumentoAmministrativo d:docs) {
            Map<String,Object> single=service.dettaglio(d.getId());
            Map<?,?> aggregateRow=(Map<?,?>)perDocumento.stream().filter(x->Objects.equals(((Map<?,?>)x).get("documentoId"),d.getId())).findFirst().orElseThrow();
            assertEquals(single.get("classificazioneProposta"),aggregateRow.get("classificazioneProposta"));
            assertEquals(single.get("statoProposta"),aggregateRow.get("statoProposta"));
        }
    }

    @Test
    void descrizioneDocumentoCompletaRecuperaTargaConFormatoLegacyEIntestatarioSenzaSnapshot() throws Exception {
        DocumentoAmministrativo legacy=parsed(109,
            "Pratica acquisto trasferimento proprietà - Targa AA 123-BB - Intestatario: M&C AUTO S.N.C.",
            "Agenzia pratiche","M&C AUTO S.N.C.",AnagraficaAmministrativa.Ruolo.FORNITORE,
            "20.73","4.56","25.29",null,true);
        legacy.setDatiEstratti("{}");
        Auto stored=stock();stored.setTarga("AA 123-BB");
        AutoRepository autos=mock(AutoRepository.class);
        when(autos.findAll()).thenReturn(List.of(stored));
        DocumentoAmministrativoRepository documents=mock(DocumentoAmministrativoRepository.class);
        when(documents.findById(109L)).thenReturn(Optional.of(legacy));
        CampioneT3Service service=new CampioneT3Service(documents,autos,mock(MovimentoRepository.class),
            mapper,mock(EsempioApprendimentoIvaRepository.class));

        Map<String,Object> detail=service.dettaglio(109L);
        assertEquals("MARGINE_LORDO_PROPOSTO",detail.get("classificazioneProposta"));
        assertEquals("STIMA_PROPOSTA_NON_CONFERMATA",detail.get("statoProposta"));
        Map<?,?> diagnostic=(Map<?,?>)detail.get("diagnosticaAnteprima");
        Map<?,?> vehicle=(Map<?,?>)diagnostic.get("veicolo");
        assertEquals(Boolean.TRUE,vehicle.get("univoco"));
        assertTrue(((List<?>)vehicle.get("targheEstratte")).contains("AA123BB"));
        Map<?,?> descriptions=(Map<?,?>)diagnostic.get("descrizioni");
        assertTrue(((List<?>)descriptions.get("fonti")).contains("DESCRIZIONE_DOCUMENTO"));
        assertTrue(((List<?>)((Map<?,?>)diagnostic.get("intestatario")).get("fonti"))
            .contains("DESCRIZIONE_ETICHETTATA"));
    }

    @Test
    void blocchiMargineEIntestatarioSonoDistintiDalleCondizioniDiRegime() throws Exception {
        DocumentoAmministrativo unknown=parsed(20,"Pratica acquisto trasferimento proprietà","Agenzia pratiche","M&C AUTO S.N.C.",
            AnagraficaAmministrativa.Ruolo.FORNITORE,"20.73","4.56","25.29",null,true);
        DocumentoAmministrativo ordinary=parsed(21,"Pratica acquisto trasferimento proprietà - Intestatario: M&C AUTO S.N.C.",
            "Agenzia pratiche","M&C AUTO S.N.C.",AnagraficaAmministrativa.Ruolo.FORNITORE,"20.73","4.56","25.29",null,true);
        com.fasterxml.jackson.databind.node.ObjectNode root=(com.fasterxml.jackson.databind.node.ObjectNode)mapper.readTree(ordinary.getDatiEstratti());
        com.fasterxml.jackson.databind.node.ObjectNode vehicle=(com.fasterxml.jackson.databind.node.ObjectNode)root.path("veicolo");
        vehicle.put("regimeIva","ORDINARIO"); vehicle.put("regimeIvaConfermato",true);
        ordinary.setDatiEstratti(mapper.writeValueAsString(root));
        DocumentoAmministrativo multiple=parsed(22,"Pratica acquisto trasferimento proprietà - VIN WVWZZZ1JZXW000001; Intestatario: M&C AUTO S.N.C.",
            "Agenzia pratiche","M&C AUTO S.N.C.",AnagraficaAmministrativa.Ruolo.FORNITORE,"20.73","4.56","25.29",null,true);
        DocumentoAmministrativo absent=parsed(23,"Pratica acquisto trasferimento proprietà - Intestatario: M&C AUTO S.N.C.",
            "Agenzia pratiche","M&C AUTO S.N.C.",AnagraficaAmministrativa.Ruolo.FORNITORE,"20.73","4.56","25.29",null,true);
        DocumentoAmministrativo conflict=parsed(24,"Pratica acquisto trasferimento proprietà - Intestatario: M&C AUTO S.N.C.; Proprietario: Cliente Test",
            "Agenzia pratiche","M&C AUTO S.N.C.",AnagraficaAmministrativa.Ruolo.FORNITORE,"20.73","4.56","25.29",null,true);
        DocumentoAmministrativo incoherent=parsed(26,"Servizi amministrativi generici","Officina","M&C AUTO S.N.C.",
            AnagraficaAmministrativa.Ruolo.FORNITORE,"20.73","4.56","25.29",null,true);
        DocumentoAmministrativoRepository documents=mock(DocumentoAmministrativoRepository.class);
        for(DocumentoAmministrativo d:List.of(unknown,ordinary,multiple,absent,conflict,incoherent))when(documents.findById(d.getId())).thenReturn(Optional.of(d));
        Auto second=new Auto();second.setId(901L);second.setMarca("TEST");second.setModello("ALTRO");second.setNumeroTelaio("WVWZZZ1JZXW000001");second.setStato(Auto.StatoAuto.Disponibile);
        com.fasterxml.jackson.databind.node.ObjectNode absentRoot=(com.fasterxml.jackson.databind.node.ObjectNode)mapper.readTree(absent.getDatiEstratti());
        ((com.fasterxml.jackson.databind.node.ObjectNode)absentRoot.path("veicolo")).put("targa","BB123CC");
        absent.setDatiEstratti(mapper.writeValueAsString(absentRoot).replace("AA123BB","BB123CC"));
        AutoRepository autos=mock(AutoRepository.class);
        when(autos.findByTargaIgnoreCase("AA123BB")).thenReturn(Optional.of(stock()));
        when(autos.findByTargaIgnoreCase("BB123CC")).thenReturn(Optional.empty());
        when(autos.findByNumeroTelaioIgnoreCase("WVWZZZ1JZXW000001")).thenReturn(Optional.of(second));
        CampioneT3Service service=new CampioneT3Service(documents,autos,mock(MovimentoRepository.class),mapper,mock(EsempioApprendimentoIvaRepository.class));

        Map<String,Object> unknownDetail=service.dettaglio(20L);
        assertEquals("DA_CONFERMARE",unknownDetail.get("ruoloPraticaSuggerito"));
        assertEquals("DA_VERIFICARE",unknownDetail.get("classificazioneProposta"));
        assertTrue(((List<?>)((Map<?,?>)unknownDetail.get("diagnosticaAnteprima")).get("motivi")).contains("INTESTATARIO_NON_DISPONIBILE"));

        Map<String,Object> ordinaryDetail=service.dettaglio(21L);
        assertEquals("DA_VERIFICARE",ordinaryDetail.get("classificazioneProposta"));
        assertTrue(((List<?>)((Map<?,?>)ordinaryDetail.get("diagnosticaAnteprima")).get("motivi")).contains("REGIME_ORDINARIO_CONFERMATO_BLOCCA_MARGINE"));

        Map<String,Object> multipleDetail=service.dettaglio(22L);
        assertEquals("DA_VERIFICARE",multipleDetail.get("classificazioneProposta"));
        assertTrue(((List<?>)((Map<?,?>)multipleDetail.get("diagnosticaAnteprima")).get("motivi")).contains("VEICOLO_NON_UNIVOCO"));

        Map<String,Object> absentDetail=service.dettaglio(23L);
        assertEquals("DA_VERIFICARE",absentDetail.get("classificazioneProposta"));
        assertTrue(((List<?>)((Map<?,?>)absentDetail.get("diagnosticaAnteprima")).get("motivi")).contains("NESSUN_VEICOLO_COINCIDENTE"));

        Map<String,Object> conflictDetail=service.dettaglio(24L);
        assertEquals("DA_VERIFICARE",conflictDetail.get("classificazioneProposta"));
        assertTrue(((List<?>)((Map<?,?>)conflictDetail.get("diagnosticaAnteprima")).get("motivi")).contains("INTESTATARIO_CONFLITTUALE"));

        Map<String,Object> incoherentDetail=service.dettaglio(26L);
        assertEquals("DA_VERIFICARE",incoherentDetail.get("classificazioneProposta"));
        assertTrue(((List<?>)((Map<?,?>)incoherentDetail.get("diagnosticaAnteprima")).get("motivi"))
            .contains("DESCRIZIONE_NON_COHERENTE_CON_PROPOSTA"));
    }

}
