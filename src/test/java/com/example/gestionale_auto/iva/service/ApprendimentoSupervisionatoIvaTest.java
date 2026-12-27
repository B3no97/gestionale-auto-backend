package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.iva.model.EsempioApprendimentoIva;
import com.example.gestionale_auto.iva.model.RegolaClassificazioneIva;
import com.example.gestionale_auto.iva.repository.EsempioApprendimentoIvaRepository;
import com.example.gestionale_auto.iva.repository.RegolaClassificazioneIvaRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ApprendimentoSupervisionatoIvaTest {
    private final EsempioApprendimentoIvaRepository examples=mock(EsempioApprendimentoIvaRepository.class);
    private final RegolaClassificazioneIvaRepository rules=mock(RegolaClassificazioneIvaRepository.class);
    private final ApprendimentoSupervisionatoIva service=new ApprendimentoSupervisionatoIva(examples,rules,new ObjectMapper());
    private final ObjectMapper mapper=new ObjectMapper();

    @BeforeEach void setup(){
        ReflectionTestUtils.setField(service,"utentiAutorizzati","simone,muse-delegato");
        ReflectionTestUtils.setField(service,"approvatoreUsername","simone");
        ReflectionTestUtils.setField(service,"sogliaEsempi",2);
        ReflectionTestUtils.setField(service,"consistenzaMinima",new BigDecimal("0.90"));
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken("simone", "", List.of()));
        when(examples.countByPatternKey(anyString())).thenReturn(0L);
        when(examples.save(any())).thenAnswer(inv->inv.getArgument(0));
    }

    @AfterEach void clearSecurityContext(){ SecurityContextHolder.clearContext(); }

    private DocumentoAmministrativo document(String number){
        DocumentoAmministrativo d=new DocumentoAmministrativo();
        d.setId(42L);d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        d.setStato(DocumentoAmministrativo.Stato.REGISTRATO);d.setNumeroDocumento(number);
        d.setDataDocumento(LocalDate.of(2026,7,10));return d;
    }

    private JsonNode root() throws Exception {
        return mapper.readTree("""
            {
              "cedentePrestatore":{"partitaIva":"01234567890"},
              "riepiloghiIva":[{"natura":"N4","aliquotaIva":"22.00","imponibile":"100.00","imposta":"22.00"}],
              "campiDocumento":{"tipoDocumento":"TD01",
                "datiBeniServiziCompleti":{"DettaglioLinee":[
                  {"Descrizione":"Riparazione freni e pastiglie","Natura":"N4","AliquotaIVA":"22.00"}]}},
              "prevalidazioneMargineN5":{"veicoloId":"12","targa":"AB123CD","vin":"VIN123",
                "provenienzaVerificata":true,"mancataDetrazioneDocumentata":true,"riferimentoProva":"doc-acquisto"}
            }
            """);
    }

    private JsonNode revision() throws Exception {
        return mapper.readTree("""
            {"stato":"CONFERMATA_STAGING","numeroVersione":2,"direzione":"ACQUISTO",
             "utente":"simone","motivo":"Conferma Simone dopo controllo",
             "righe":[{"numeroRiga":1,"trattamento":"ORDINARIO","classificazione":"SPESA_DETRAIBILE",
               "percentualeDetraibilita":100,"veicoloId":"12",
               "xmlOriginale":{"natura":"N4","aliquotaIva":"22.00","imponibile":"100.00","imposta":"22.00"}}]}
            """);
    }

    @Test void registraSoloConfermeDiRevisoriEsplicitamenteAutorizzati() throws Exception {
        int saved=service.registraConferma(document("FT-42"),root(),revision(),"utente-non-autorizzato");
        assertEquals(0,saved);
        verify(examples,never()).save(any());
    }

    @Test void museDelegatoAutorizzatoPuoGenerareEsempiSoloConConfermaPersistita() throws Exception {
        when(examples.existsByDocumentoIdAndVersioneRevisioneAndNumeroRiga(42L,2,1)).thenReturn(false);
        assertEquals(1,service.registraConferma(document("FT-42"),root(),revision(),"muse-delegato"));
        ArgumentCaptor<EsempioApprendimentoIva> captor=ArgumentCaptor.forClass(EsempioApprendimentoIva.class);
        verify(examples).save(captor.capture());
        assertEquals("muse-delegato",captor.getValue().getRevisore());
    }

    @Test void nonApprendeDaProposteNonConfermate() throws Exception {
        JsonNode proposed=mapper.readTree(revision().toString().replace("CONFERMATA_STAGING","DA_CONFERMARE"));
        assertEquals(0,service.registraConferma(document("FT-42"),root(),proposed,"simone"));
        verify(examples,never()).save(any());
    }

    @Test void registraEsempioCompletoVersionatoSoloUnaVoltaPerRigaERevisione() throws Exception {
        DocumentoAmministrativo d=document("FT-42");
        JsonNode root=root(), revision=revision();
        when(examples.existsByDocumentoIdAndVersioneRevisioneAndNumeroRiga(42L,2,1)).thenReturn(false,true);
        assertEquals(1,service.registraConferma(d,root,revision,"simone"));
        assertEquals(0,service.registraConferma(d,root,revision,"simone"));
        ArgumentCaptor<EsempioApprendimentoIva> captor=ArgumentCaptor.forClass(EsempioApprendimentoIva.class);
        verify(examples,times(1)).save(captor.capture());
        EsempioApprendimentoIva e=captor.getValue();
        assertEquals("01234567890",e.getPivaFornitore());
        assertEquals("TD01",e.getTipoDocumento());
        assertEquals("N4",e.getNatura());
        assertEquals("AB123CD",e.getTarga());
        assertEquals("VIN123",e.getVin());
        assertEquals(12L,e.getVeicoloId());
        assertEquals("SPESA_DETRAIBILE",e.getClassificazione());
        assertEquals(new BigDecimal("100"),e.getDetraibilita());
        assertEquals("simone",e.getRevisore());
        assertEquals(2,e.getVersioneRevisione());
        assertEquals(BigDecimal.ONE,e.getConfidenza());
        assertNotNull(e.getPatternKey());
        assertNotNull(e.getFingerprint());
        assertTrue(e.getDescrizioneNormalizzata().contains("riparazione freni"));
    }

    @Test void escludeDocumentiTestDuplicatiEAnnullati() throws Exception {
        JsonNode root=root(), revision=revision();
        assertEquals(0,service.registraConferma(document("TEST-42"),root,revision,"simone"));
        JsonNode duplicate=mapper.readTree(root.toString().replace("\"riferimentoProva\":\"doc-acquisto\"","\"riferimentoProva\":\"doc-acquisto\"").replace("\"prevalidazioneMargineN5\":{","\"duplicato\":true,\"prevalidazioneMargineN5\":{"));
        assertEquals(0,service.registraConferma(document("FT-43"),duplicate,revision,"simone"));
        verify(examples,never()).save(any());
    }

    @Test void correzioneConfermataAggiungeUnaNuovaVersioneSenzaSovrascrivereLEsempioPrecedente() throws Exception {
        when(examples.existsByDocumentoIdAndVersioneRevisioneAndNumeroRiga(42L,2,1)).thenReturn(false);
        when(examples.existsByDocumentoIdAndVersioneRevisioneAndNumeroRiga(42L,3,1)).thenReturn(false);
        when(examples.countByPatternKey(anyString())).thenReturn(0L,1L);
        JsonNode original=revision();
        com.fasterxml.jackson.databind.node.ObjectNode corrected=(com.fasterxml.jackson.databind.node.ObjectNode)revision();
        corrected.put("numeroVersione",3);
        corrected.put("motivo","Correzione Simone dopo nuova verifica");
        com.fasterxml.jackson.databind.node.ObjectNode row=(com.fasterxml.jackson.databind.node.ObjectNode)corrected.path("righe").get(0);
        row.put("classificazione","SPESA_INDETRAIBILE");
        row.put("percentualeDetraibilita",0);
        assertEquals(1,service.registraConferma(document("FT-42"),root(),original,"simone"));
        assertEquals(1,service.registraConferma(document("FT-42"),root(),corrected,"simone"));
        ArgumentCaptor<EsempioApprendimentoIva> captor=ArgumentCaptor.forClass(EsempioApprendimentoIva.class);
        verify(examples,times(2)).save(captor.capture());
        List<EsempioApprendimentoIva> saved=captor.getAllValues();
        assertEquals(1,saved.get(0).getVersioneEsempio());
        assertEquals(2,saved.get(1).getVersioneEsempio());
        assertEquals(2,saved.get(0).getVersioneRevisione());
        assertEquals(3,saved.get(1).getVersioneRevisione());
        assertNotEquals(saved.get(0).getFingerprint(),saved.get(1).getFingerprint());
        assertNotEquals(saved.get(0).getClassificazione(),saved.get(1).getClassificazione());
    }

    @Test void nonApprendeUnaSecondaCopiaDellaStessaFatturaConIdDocumentoDiverso() throws Exception {
        when(examples.existsByDocumentoIdAndVersioneRevisioneAndNumeroRiga(42L,2,1)).thenReturn(false);
        when(examples.existsByPivaFornitoreAndTipoDocumentoAndNumeroDocumentoAndDataDocumentoAndNumeroRigaAndDocumentoIdNot(
            "01234567890","TD01","FT-42",java.time.LocalDate.of(2026,7,10),1,42L)).thenReturn(true);
        assertEquals(0,service.registraConferma(document("FT-42"),root(),revision(),"simone"));
        verify(examples,never()).save(any());
    }

    @Test void casiSimiliNonProduconoMaiConfidenzaAltaSenzaRegolaApprovata() throws Exception {
        EsempioApprendimentoIva a=new EsempioApprendimentoIva();
        a.setId(1L);a.setPivaFornitore("01234567890");a.setTipoDocumento("TD01");a.setNatura("N4");
        a.setAliquota(new BigDecimal("22.00"));a.setParoleChiave("freni pastiglie riparazione");
        a.setCategoria("RIPARAZIONI");a.setTrattamento("ORDINARIO");a.setClassificazione("SPESA_DETRAIBILE");
        a.setRevisore("simone");a.setMotivazione("Controllo");a.setConfermatoIl(java.time.Instant.now());
        when(examples.findTop500ByOrderByConfermatoIlDescIdDesc()).thenReturn(List.of(a));
        DocumentoAmministrativo d=document("FT-44");
        Map<String,Object> proposal=service.proposta(d,root(),root().path("riepiloghiIva").get(0),0,List.of());
        assertEquals("ECCEZIONE",proposal.get("stato"));
        assertEquals("BASSA",proposal.get("confidenza"));
        assertEquals(false,proposal.get("applicato"));
        assertFalse("ALTA".equals(proposal.get("confidenza")));
    }

    @Test void propostaN5NonDiventaAltaSenzaVeicoloEsistenteEProveCollegate() throws Exception {
        JsonNode n5Root=mapper.readTree("""
            {"cedentePrestatore":{"partitaIva":"01234567890"},
             "riepiloghiIva":[{"natura":"N5","aliquotaIva":"0.00"}],
             "campiDocumento":{"tipoDocumento":"TD01","datiBeniServiziCompleti":{"DettaglioLinee":[
               {"Descrizione":"Acquisto veicolo usato","Natura":"N5","AliquotaIVA":"0.00"}]}},
             "prevalidazioneMargineN5":{"veicoloId":"12","targa":"AB123CD","vin":"VIN123",
               "provenienzaVerificata":true,"mancataDetrazioneDocumentata":true,"riferimentoProva":"atto-acquisto"}}
            """);
        JsonNode n5Revision=mapper.readTree("""
            {"stato":"CONFERMATA_STAGING","numeroVersione":2,"direzione":"ACQUISTO","motivo":"Verificato da Simone",
             "righe":[{"numeroRiga":1,"trattamento":"REGIME_MARGINE","classificazione":"ACQUISTO_VEICOLO_MARGINE",
               "percentualeDetraibilita":0,"veicoloId":"12",
               "xmlOriginale":{"natura":"N5","aliquotaIva":"0.00"}}]}
            """);
        when(examples.existsByDocumentoIdAndVersioneRevisioneAndNumeroRiga(anyLong(),eq(2),eq(1))).thenReturn(false);
        DocumentoAmministrativo firstDoc=document("FT-N5-1");
        assertEquals(1,service.registraConferma(firstDoc,n5Root,n5Revision,"simone"));
        ArgumentCaptor<EsempioApprendimentoIva> captor=ArgumentCaptor.forClass(EsempioApprendimentoIva.class);
        verify(examples).save(captor.capture());
        EsempioApprendimentoIva first=captor.getValue();
        EsempioApprendimentoIva second=new EsempioApprendimentoIva();
        second.setId(99L);second.setPatternKey(first.getPatternKey());second.setPivaFornitore(first.getPivaFornitore());
        second.setTipoDocumento(first.getTipoDocumento());second.setDirezione(first.getDirezione());
        second.setNatura(first.getNatura());second.setAliquota(first.getAliquota());
        second.setDescrizioneNormalizzata(first.getDescrizioneNormalizzata());second.setParoleChiave(first.getParoleChiave());
        second.setVeicoloId(first.getVeicoloId());second.setRegimeVeicolo(first.getRegimeVeicolo());
        second.setIntestatarioPratica(first.getIntestatarioPratica());second.setCategoria(first.getCategoria());
        second.setTrattamento(first.getTrattamento());second.setClassificazione(first.getClassificazione());
        second.setDetraibilita(first.getDetraibilita());second.setRevisore("muse-delegato");
        second.setMotivazione("Seconda conferma");second.setConfermatoIl(java.time.Instant.now());
        when(examples.findTop500ByOrderByConfermatoIlDescIdDesc()).thenReturn(List.of(first,second));
        when(examples.findByPatternKeyOrderByConfermatoIlAscIdAsc(first.getPatternKey())).thenReturn(List.of(first,second));
        RegolaClassificazioneIva rule=new RegolaClassificazioneIva();
        rule.setId(9L);rule.setVersione(1);rule.setStato(RegolaClassificazioneIva.Stato.ATTIVA);
        rule.setPivaFornitore("01234567890");rule.setDirezione("ACQUISTO");rule.setTipoDocumento("TD01");
        rule.setNatura("N5");rule.setAliquota(BigDecimal.ZERO);rule.setVeicoloId(12L);
        rule.setTrattamento("REGIME_MARGINE");rule.setClassificazione("ACQUISTO_VEICOLO_MARGINE");
        rule.setPercentualeDetraibilita(BigDecimal.ZERO);
        Map<String,Object> proposal=service.proposta(firstDoc,n5Root,n5Root.path("riepiloghiIva").get(0),0,List.of(rule),List.of(first,second));
        assertEquals("ECCEZIONE",proposal.get("stato"));
        assertEquals("MEDIA",proposal.get("confidenza"));
        assertEquals(false,proposal.get("applicato"));
    }

    @Test void correzioniConflittualiAbbassanoIlPesoDeterministicoDelFornitore() throws Exception {
        EsempioApprendimentoIva a=new EsempioApprendimentoIva();
        a.setId(11L);a.setPivaFornitore("01234567890");a.setTipoDocumento("TD01");a.setNatura("N4");
        a.setAliquota(new BigDecimal("22.00"));a.setParoleChiave("freni pastiglie riparazione");
        a.setCategoria("RIPARAZIONI");a.setTrattamento("ORDINARIO");a.setClassificazione("SPESA_DETRAIBILE");
        a.setRevisore("simone");a.setMotivazione("Conferma");a.setConfermatoIl(java.time.Instant.now());
        EsempioApprendimentoIva b=new EsempioApprendimentoIva();
        b.setId(12L);b.setPivaFornitore(a.getPivaFornitore());b.setTipoDocumento(a.getTipoDocumento());b.setNatura(a.getNatura());
        b.setAliquota(a.getAliquota());b.setParoleChiave(a.getParoleChiave());b.setCategoria("SERVIZI_GENERALI");
        b.setTrattamento("ORDINARIO");b.setClassificazione("SPESA_INDETRAIBILE");
        b.setRevisore("muse-delegato");b.setMotivazione("Correzione supervisionata");b.setConfermatoIl(java.time.Instant.now());
        when(examples.findTop500ByOrderByConfermatoIlDescIdDesc()).thenReturn(List.of(a,b));
        DocumentoAmministrativo d=document("FT-46");
        Map<String,Object> proposal=service.proposta(d,root(),root().path("riepiloghiIva").get(0),0,List.of());
        @SuppressWarnings("unchecked") Map<String,Integer> weights=(Map<String,Integer>)proposal.get("pesiSimilarita");
        assertTrue(weights.get("pivaFornitore")<30);
        assertEquals("CONFLITTO",proposal.get("stato"));
        assertEquals(false,proposal.get("applicato"));
    }

    @Test void candidatoRichiedeApprovatoreSogliaCoerenzaEVersioneEsplicita() throws Exception {
        when(examples.existsByDocumentoIdAndVersioneRevisioneAndNumeroRiga(42L,2,1)).thenReturn(false);
        service.registraConferma(document("FT-47"),root(),revision(),"simone");
        ArgumentCaptor<EsempioApprendimentoIva> captor=ArgumentCaptor.forClass(EsempioApprendimentoIva.class);
        verify(examples).save(captor.capture());
        EsempioApprendimentoIva first=captor.getValue();
        EsempioApprendimentoIva second=new EsempioApprendimentoIva();
        second.setId(88L);second.setFingerprint("f".repeat(64));second.setPatternKey(first.getPatternKey());
        second.setPivaFornitore(first.getPivaFornitore());second.setTipoDocumento(first.getTipoDocumento());
        second.setDirezione(first.getDirezione());second.setNatura(first.getNatura());second.setAliquota(first.getAliquota());
        second.setDescrizioneNormalizzata(first.getDescrizioneNormalizzata());second.setParoleChiave(first.getParoleChiave());
        second.setVeicoloId(first.getVeicoloId());second.setIntestatarioPratica(first.getIntestatarioPratica());
        second.setCategoria(first.getCategoria());second.setTrattamento(first.getTrattamento());
        second.setClassificazione(first.getClassificazione());second.setDetraibilita(first.getDetraibilita());
        second.setRegimeVeicolo(first.getRegimeVeicolo());second.setRevisore("muse-delegato");
        second.setMotivazione("Conferma coerente");second.setConfermatoIl(java.time.Instant.now());
        when(examples.findAllByOrderByConfermatoIlAscIdAsc()).thenReturn(List.of(first,second));
        when(examples.findByPatternKeyOrderByConfermatoIlAscIdAsc(first.getPatternKey())).thenReturn(List.of(first,second));
        Map<String,Object> candidate=service.candidati().get(0);
        assertEquals(true,candidate.get("promozionabile"));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
            new org.springframework.security.authentication.UsernamePasswordAuthenticationToken("simone","test"));
        try {
            assertThrows(org.springframework.web.server.ResponseStatusException.class,
                ()->service.candidatoRegola(first.getPatternKey(),"versione-obsoleta","PROMUOVI REGOLA CANDIDATA"));
            var promoted=service.candidatoRegola(first.getPatternKey(),(String)candidate.get("versioneCandidata"),"PROMUOVI REGOLA CANDIDATA");
            assertEquals(2,promoted.esempi());
            assertEquals(first.getPivaFornitore(),promoted.regola().pivaFornitore());
            assertEquals("ORDINARIO",promoted.regola().trattamento());
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
    }

    @Test void propostaAltaRichiedeRegolaAttivaPatternCoerenteESempiSufficienti() throws Exception {
        DocumentoAmministrativo d=document("FT-45");
        JsonNode root=root(), original=root.path("riepiloghiIva").get(0);
        // Il pattern key viene ricavato dal primo esempio prodotto dal percorso di conferma supervisionata.
        when(examples.existsByDocumentoIdAndVersioneRevisioneAndNumeroRiga(42L,2,1)).thenReturn(false);
        service.registraConferma(d,root,revision(),"simone");
        ArgumentCaptor<EsempioApprendimentoIva> captor=ArgumentCaptor.forClass(EsempioApprendimentoIva.class);
        verify(examples).save(captor.capture());
        EsempioApprendimentoIva first=captor.getValue();
        EsempioApprendimentoIva second=new EsempioApprendimentoIva();
        second.setId(2L);second.setPatternKey(first.getPatternKey());second.setPivaFornitore(first.getPivaFornitore());
        second.setTipoDocumento(first.getTipoDocumento());second.setNatura(first.getNatura());second.setAliquota(first.getAliquota());
        second.setParoleChiave(first.getParoleChiave());second.setCategoria(first.getCategoria());
        second.setTrattamento(first.getTrattamento());second.setClassificazione(first.getClassificazione());
        second.setDetraibilita(first.getDetraibilita());second.setRevisore("muse-delegato");
        second.setMotivazione("Secondo esempio");second.setConfermatoIl(java.time.Instant.now());
        when(examples.findTop500ByOrderByConfermatoIlDescIdDesc()).thenReturn(List.of(first,second));
        when(examples.findByPatternKeyOrderByConfermatoIlAscIdAsc(first.getPatternKey())).thenReturn(List.of(first,second));
        RegolaClassificazioneIva rule=new RegolaClassificazioneIva();
        rule.setId(5L);rule.setVersione(3);rule.setStato(RegolaClassificazioneIva.Stato.ATTIVA);
        rule.setDirezione("ACQUISTO");rule.setTipoDocumento("TD01");rule.setPivaFornitore("01234567890");
        rule.setNatura("N4");rule.setAliquota(new BigDecimal("22.00"));rule.setDescrizioneContiene("riparazione");
        rule.setTrattamento("ORDINARIO");rule.setClassificazione("SPESA_DETRAIBILE");rule.setPercentualeDetraibilita(new BigDecimal("100"));
        Map<String,Object> proposal=service.proposta(d,root,original,0,List.of(rule));
        assertEquals("ALTA",proposal.get("confidenza"));
        assertEquals("PROPOSTA",proposal.get("stato"));
        assertEquals(false,proposal.get("applicato"));
        assertEquals(5L,proposal.get("regolaId"));
    }
}
