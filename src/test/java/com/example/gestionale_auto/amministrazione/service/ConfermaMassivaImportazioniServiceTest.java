package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.*;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.repository.ImportazioneDocumentaleRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ConfermaMassivaImportazioniServiceTest {
    @Test
    void elabora50ElementiSequenzialmenteIsolandoErroreEDuplicato() throws Exception {
        ImportazioneDocumentaleRepository repository=mock(ImportazioneDocumentaleRepository.class);
        CodaImportazioniService coda=mock(CodaImportazioniService.class);
        var service=new ConfermaMassivaImportazioniService(repository,coda,new com.fasterxml.jackson.databind.ObjectMapper());
        List<ImportazioneConfermaMassivaItemRequest> richiesti=new ArrayList<>();
        Map<Long,ImportazioneDocumentale> righe=new HashMap<>();
        for(long id=1;id<=50;id++){
            ImportazioneDocumentale e=new ImportazioneDocumentale();
            e.setId(id); e.setStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
            e.setNomeOriginale("fattura-"+id+".xml"); e.setPercorsoStorage("tmp/"+id);
            boolean ambiguo=id>=36 && id<=40;
            boolean incompleto=id>=41 && id<=45;
            String direzione=id<=20?"ACQUISTO":id<=35?"VENDITA":ambiguo?"DA_VERIFICARE":"ACQUISTO";
            String tipoPreview=id<=20?"FATTURA_ACQUISTO":id<=35?"FATTURA_VENDITA":ambiguo?"ALTRO":"FATTURA_ACQUISTO";
            e.setSha256(id>=46?"hash-"+(id-45):"hash-"+id);
            e.setAnteprimaJson("""
                {"tipoSuggerito":"%s","campiDocumento":{"data":"2026-12-01","direzioneSuggerita":"%s","importoTotaleDocumento":"122.00"},"riepiloghiIva":[{"imponibile":"100.00"%s}],"avvisi":[]}
                """.formatted(tipoPreview,direzione,incompleto?"":",\"imposta\":\"22.00\""));
            righe.put(id,e);
            var tipo=DocumentoAmministrativo.Tipo.valueOf(tipoPreview);
            DocumentoRequest doc=new DocumentoRequest(tipo,null,"N-"+id, LocalDate.parse("2026-12-01"),null,null,
                new BigDecimal("100.00"),new BigDecimal("22.00"),new BigDecimal("122.00"),"EUR","Test sintetico");
            richiesti.add(new ImportazioneConfermaMassivaItemRequest(id,new ImportazioneConfermaRequest(doc,null)));
            when(repository.findById(id)).thenReturn(Optional.of(e));
        }
        when(coda.conferma(eq(17L),any())).thenThrow(new ResponseStatusException(HttpStatus.CONFLICT,"errore sintetico"));
        when(repository.findAllBySha256(anyString())).thenAnswer(inv -> righe.values().stream()
            .filter(e -> Objects.equals(e.getSha256(), inv.getArgument(0, String.class))).toList());
        when(coda.conferma(argThat((Long id)->id!=17L),any())).thenAnswer(inv->{
            Long id=inv.getArgument(0); DocumentoAmministrativo d=new DocumentoAmministrativo(); d.setId(id+1000);
            righe.get(id).setStato(ImportazioneDocumentale.Stato.REGISTRATA); righe.get(id).setDocumentoId(d.getId());
            return d;
        });
        int registrati=0, giaRegistrati=0, bloccati=0, errori=0, richiestiTotali=0;
        for (int offset=0; offset<richiesti.size(); offset+=5) {
            var blocco = richiesti.subList(offset, Math.min(offset+5, richiesti.size()));
            var parziale = service.conferma(new ImportazioneConfermaMassivaRequest(blocco));
            assertTrue(parziale.richiesti() <= 5);
            registrati += parziale.registrati();
            giaRegistrati += parziale.giaRegistrati();
            bloccati += parziale.bloccati();
            errori += parziale.errori();
            richiestiTotali += parziale.richiesti();
        }
        assertEquals(34,registrati);
        assertEquals(0,giaRegistrati);
        assertEquals(1,errori);
        assertEquals(15,bloccati);
        assertEquals(50,richiestiTotali);
        verify(coda,times(35)).conferma(anyLong(),any());
    }



    @Test
    void rifiutaRichiestaMassivaOltreCinqueElementi() {
        ImportazioneDocumentaleRepository repository=mock(ImportazioneDocumentaleRepository.class);
        CodaImportazioniService coda=mock(CodaImportazioniService.class);
        var service=new ConfermaMassivaImportazioniService(repository,coda,new com.fasterxml.jackson.databind.ObjectMapper());
        var doc=new DocumentoRequest(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,null,"A",
            LocalDate.of(2026,12,1),null,null,BigDecimal.ONE,BigDecimal.ZERO,BigDecimal.ONE,"EUR","test");
        var item=new ImportazioneConfermaMassivaItemRequest(1L,new ImportazioneConfermaRequest(doc,null));
        var request=new ImportazioneConfermaMassivaRequest(List.of(item,item,item,item,item,item));
        ResponseStatusException errore=assertThrows(ResponseStatusException.class,()->service.conferma(request));
        assertEquals(HttpStatus.BAD_REQUEST,errore.getStatusCode());
        assertTrue(errore.getReason().contains("5 elementi"));
        verifyNoInteractions(coda);
    }

    @Test
    void tipologiaNonSupportataRestaBloccataAncheConDirezioneRiconosciuta() {
        ImportazioneDocumentaleRepository repository=mock(ImportazioneDocumentaleRepository.class);
        CodaImportazioniService coda=mock(CodaImportazioniService.class);
        var service=new ConfermaMassivaImportazioniService(repository,coda,new com.fasterxml.jackson.databind.ObjectMapper());
        ImportazioneDocumentale e=new ImportazioneDocumentale();
        e.setId(91L); e.setStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
        e.setPercorsoStorage("tmp/91"); e.setSha256("hash-91"); e.setNomeOriginale("nota-credito.xml");
        e.setAnteprimaJson("""
            {"tipoSuggerito":"NOTA_CREDITO","campiDocumento":{"data":"2026-12-01",
             "direzioneSuggerita":"ACQUISTO","importoTotaleDocumento":"122.00"},
             "riepiloghiIva":[{"imponibile":"100.00","imposta":"22.00"}],"avvisi":[]}
            """);
        when(repository.findById(91L)).thenReturn(Optional.of(e));
        when(repository.findAllBySha256("hash-91")).thenReturn(List.of(e));

        var riepilogo=service.riepilogo(List.of(91L));

        assertEquals(0,riepilogo.validi());
        assertEquals(1,riepilogo.bloccati());
        assertTrue(riepilogo.elementi().get(0).motivi().stream()
            .anyMatch(m -> m.contains("Tipologia non supportata")));
        verifyNoInteractions(coda);
    }

    @Test
    void retryDiElementoGiaRegistratoNonRicreaIlDocumento() throws Exception {
        ImportazioneDocumentaleRepository repository=mock(ImportazioneDocumentaleRepository.class);
        CodaImportazioniService coda=mock(CodaImportazioniService.class);
        var service=new ConfermaMassivaImportazioniService(repository,coda,new com.fasterxml.jackson.databind.ObjectMapper());
        ImportazioneDocumentale e=new ImportazioneDocumentale();
        e.setId(7L); e.setStato(ImportazioneDocumentale.Stato.REGISTRATA); e.setDocumentoId(77L);
        when(repository.findById(7L)).thenReturn(Optional.of(e));
        var doc=new DocumentoRequest(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,null,"A",LocalDate.now(),null,null,
            BigDecimal.ONE,BigDecimal.ZERO,BigDecimal.ONE,"EUR","retry");
        var result=service.conferma(new ImportazioneConfermaMassivaRequest(List.of(
            new ImportazioneConfermaMassivaItemRequest(7L,new ImportazioneConfermaRequest(doc,null)))));
        assertEquals(1,result.giaRegistrati());
        verifyNoInteractions(coda);
    }
}
