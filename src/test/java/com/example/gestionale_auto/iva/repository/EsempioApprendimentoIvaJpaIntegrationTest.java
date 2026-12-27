package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.EsempioApprendimentoIva;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import java.math.BigDecimal;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:iva-apprendimento;MODE=MySQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS gestionale_auto",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
    "spring.jpa.properties.hibernate.default_schema=gestionale_auto",
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class EsempioApprendimentoIvaJpaIntegrationTest {
    @Autowired private EsempioApprendimentoIvaRepository repository;

    private EsempioApprendimentoIva example() {
        EsempioApprendimentoIva e=new EsempioApprendimentoIva();
        e.setDocumentoId(501L);e.setVersioneRevisione(2);e.setNumeroRiga(1);e.setVersioneEsempio(1);
        e.setFingerprint("a".repeat(64));e.setSnapshotHash("b".repeat(64));e.setPatternKey("c".repeat(64));
        e.setPivaFornitore("01234567890");e.setNumeroDocumento("FT/501");e.setDataDocumento(java.time.LocalDate.of(2026,7,10));
        e.setDirezione("ACQUISTO");e.setTipoDocumento("TD01");
        e.setNatura("N4");e.setAliquota(new BigDecimal("22.000"));
        e.setDescrizioneNormalizzata("riparazione freni");e.setParoleChiave("freni riparazione");
        e.setTarga("AB123CD");e.setVin("VIN123");e.setVeicoloId(77L);e.setRegimeVeicolo("ORDINARIO");
        e.setIntestatarioPratica("ACQUISTO");e.setCategoria("RIPARAZIONI");
        e.setTrattamento("ORDINARIO");e.setClassificazione("SPESA_DETRAIBILE");
        e.setDetraibilita(new BigDecimal("100.000"));e.setMotivazione("Conferma supervisionata");
        e.setConfidenza(BigDecimal.ONE);e.setRevisore("simone");e.setConfermatoIl(Instant.parse("2026-12-27T12:00:00Z"));
        e.setFeatureJson("{\"origine\":\"conferma\"}");
        return e;
    }

    @Test void persisteEsempioVersionatoEImpedisceDuplicatiStessaRigaRevisione() {
        EsempioApprendimentoIva saved=repository.saveAndFlush(example());
        assertNotNull(saved.getId());
        assertEquals("01234567890",repository.findById(saved.getId()).orElseThrow().getPivaFornitore());
        assertTrue(repository.existsByPivaFornitoreAndTipoDocumentoAndNumeroDocumentoAndDataDocumentoAndNumeroRigaAndDocumentoIdNot(
            "01234567890","TD01","FT/501",java.time.LocalDate.of(2026,7,10),1,999L));
        assertFalse(repository.existsByPivaFornitoreAndTipoDocumentoAndNumeroDocumentoAndDataDocumentoAndNumeroRigaAndDocumentoIdNot(
            "01234567890","TD01","FT/501",java.time.LocalDate.of(2026,7,10),1,501L));
        EsempioApprendimentoIva duplicate=example();
        duplicate.setFingerprint("d".repeat(64));
        assertThrows(DataIntegrityViolationException.class,()->repository.saveAndFlush(duplicate));
    }
}
