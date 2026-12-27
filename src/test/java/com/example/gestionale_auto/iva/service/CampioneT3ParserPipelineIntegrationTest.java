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

/** End-to-end parser -> snapshot importabile -> dettaglio e anteprima aggregata. */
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
            parsed(2,"Pratica trasferimento proprietà", "Agenzia pratiche", "M&C AUTO S.N.C.", AnagraficaAmministrativa.Ruolo.CLIENTE,"37.55","8.26","45.81",null,true),
            parsed(3,"Carburante gasolio", "Distributore carburante", "M&C AUTO S.N.C.", AnagraficaAmministrativa.Ruolo.FORNITORE,"288.55","63.48","352.03",null,true),
            parsed(4,"Pratica acquisto trasferimento proprietà", "Agenzia pratiche", "M&C AUTO S.N.C.", AnagraficaAmministrativa.Ruolo.FORNITORE,"20.73","4.56","25.29",null,true),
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
        assertEquals("VENDITA",saleDetail.get("ruoloPraticaSuggerito"));
        assertEquals("PRATICA_VENDITA",saleDetail.get("classificazioneProposta"));
        assertEquals("PRATICA_ACQUISTO_PROPOSTA",service.dettaglio(4L).get("classificazioneProposta"));
        assertEquals("RIPARAZIONE_MARGINE_PROPOSTA",service.dettaglio(6L).get("classificazioneProposta"));
        Map<String,Object> preview=service.anteprimaAggregata(List.of(1L,2L,3L,4L,5L,6L,7L,8L),dal,al);
        assertEquals(new BigDecimal("348.14"),preview.get("creditoOrdinarioStimato"));
        assertEquals(new BigDecimal("71.74"),preview.get("creditoSospesoStimato"));
        assertEquals(new BigDecimal("0.00"),preview.get("ivaDaVerificareStimata"));
        assertEquals(new BigDecimal("419.88"),preview.get("totaleIvaRiconciliato"));
        assertEquals(new BigDecimal("59.56"),preview.get("margineLordoProposto"));
        assertEquals(5,((List<?>)preview.get("componentiFiscali")).size());
        List<?> perDocumento=(List<?>)preview.get("dettaglioDocumenti");
        assertTrue(perDocumento.stream().anyMatch(x->"PRATICA_VENDITA".equals(((Map<?,?>)x).get("classificazioneProposta"))));
        assertTrue(perDocumento.stream().anyMatch(x->"PRATICA_ACQUISTO_PROPOSTA".equals(((Map<?,?>)x).get("classificazioneProposta"))));
        assertTrue(perDocumento.stream().anyMatch(x->"RIPARAZIONE_MARGINE_PROPOSTA".equals(((Map<?,?>)x).get("classificazioneProposta"))));
        assertTrue(perDocumento.stream().allMatch(x->((Map<?,?>)x).containsKey("diagnostica")));
        Map<?,?> diagnostic=(Map<?,?>)((Map<?,?>)perDocumento.get(3)).get("diagnostica");
        assertEquals("NON_CLASSIFICATO_DA_CONFERMARE",((Map<?,?>)diagnostic.get("regimeVeicolo")).get("stato"));
    }
}