package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.iva.model.EsempioApprendimentoIva;
import com.example.gestionale_auto.iva.repository.EsempioApprendimentoIvaRepository;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import com.example.gestionale_auto.repository.MovimentoRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DataJpaTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:campione-t3;MODE=MySQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS gestionale_auto",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
    "spring.jpa.properties.hibernate.default_schema=gestionale_auto"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class CampioneT3ServiceJpaIntegrationTest {
    @Autowired private EsempioApprendimentoIvaRepository esempi;

    private DocumentoAmministrativo documento() {
        DocumentoAmministrativo d=new DocumentoAmministrativo();
        d.setId(9001L); d.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        d.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
        d.setNumeroDocumento("T3-SYNTH-01"); d.setDataDocumento(LocalDate.of(2026,10,10));
        d.setImponibile(new BigDecimal("100.00")); d.setImposta(new BigDecimal("22.00"));
        d.setTotale(new BigDecimal("122.00"));
        d.setDatiEstratti("{\"riepiloghiIva\":[{\"natura\":\"N4\",\"aliquotaIva\":\"22.00\"}],\"campiDocumento\":{\"datiBeniServiziCompleti\":{\"DettaglioLinee\":[{\"Descrizione\":\"ricambio sintetico\"}]}}}");
        return d;
    }

    @Test void confermaT3PersisteSuH2EdEIdempotenteSenzaEffettiCollaterali() {
        DocumentoAmministrativo d=documento();
        DocumentoAmministrativoRepository docs=mock(DocumentoAmministrativoRepository.class);
        AutoRepository autos=mock(AutoRepository.class);
        MovimentoRepository moves=mock(MovimentoRepository.class);
        when(docs.findById(d.getId())).thenReturn(Optional.of(d));
        CampioneT3Service service=new CampioneT3Service(docs,autos,moves,new ObjectMapper(),esempi);

        Map<String,Object> request=Map.of("ruoloPratica","ACQUISTO","provenienzaVerificata",false,
            "mancataDetrazioneDocumentata",false,"classificazione","CAMPIONE_T3_DA_VALUTARE",
            "trattamento","NON_APPLICATO","motivazione","Fixture sintetica H2");
        Map<String,Object> first=service.conferma(d.getId(),request,"admin");
        Map<String,Object> second=service.conferma(d.getId(),request,"admin");

        assertEquals(false,first.get("applicato"));
        assertEquals(false,first.get("idempotente"));
        assertEquals(true,second.get("idempotente"));
        assertEquals(first.get("esempioId"),second.get("esempioId"));
        EsempioApprendimentoIva stored=esempi.findByFingerprint(esempi.findAll().get(0).getFingerprint()).orElseThrow();
        assertEquals("admin",stored.getRevisore());
        assertEquals("CAMPIONE_T3",stored.getCategoria());
        assertEquals("T3",stored.getTipoDocumento());
        assertTrue(stored.getFeatureJson().contains("\"origine\":\"CAMPIONE_T3\""));
        assertTrue(stored.getFeatureJson().contains("\"applicato\":false"));
        assertEquals(d.getDatiEstratti(),documento().getDatiEstratti());
        verify(docs,never()).save(any());
        verify(autos,never()).save(any());
        verify(moves,never()).save(any());
    }

    @Test void impedisceConfermaNonAdminEN5SenzaAttestazione() {
        DocumentoAmministrativo d=documento();
        DocumentoAmministrativoRepository docs=mock(DocumentoAmministrativoRepository.class);
        when(docs.findById(d.getId())).thenReturn(Optional.of(d));
        CampioneT3Service service=new CampioneT3Service(docs,mock(AutoRepository.class),mock(MovimentoRepository.class),new ObjectMapper(),esempi);
        Map<String,Object> req=Map.of("ruoloPratica","ACQUISTO");
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.conferma(d.getId(),req,"simone"));
        d.setDatiEstratti("{\"DatiRiepilogo\":[{\"Natura\":\"N5\"}]}");
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.conferma(d.getId(),req,"admin"));
        assertTrue(esempi.findAll().isEmpty());
    }
}
