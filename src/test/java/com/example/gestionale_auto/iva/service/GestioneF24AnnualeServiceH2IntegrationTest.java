package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.iva.dto.DifferimentoIvaResponse;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.dto.DifferimentoIvaResponse;
import com.example.gestionale_auto.iva.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DataJpaTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:iva-differimenti;MODE=MySQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS gestionale_auto",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
    "spring.jpa.properties.hibernate.default_schema=gestionale_auto"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class GestioneF24AnnualeServiceH2IntegrationTest {
    @Autowired private TestEntityManager entityManager;
    @Autowired private IvaDifferimentoTrimestraleRepository differimenti;
    @Autowired private IvaRiconciliazioneAnnualeRepository annuali;
    @Autowired private PropostaF24AnnualeIvaRepository proposte;
    @Autowired private LiquidazionePeriodicaIvaRepository liquidazioni;
    @Autowired private ConfigurazioneIvaRepository configurazioni;

    @Test
    void persisteEAssorbeUnaSolaVoltaIlDifferimentoTraQ1EQ2() {
        ConfigurazioneIva config = new ConfigurazioneIva();
        config.setStato(StatoConfigurazioneIva.CONFERMATA);
        config.setPeriodicita(PeriodicitaIva.TRIMESTRALE);
        config.setRegimeVersamentoTrimestrale(RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542);
        configurazioni.saveAndFlush(config);

        LiquidazionePeriodicaIva q1 = liquidazione(LocalDate.of(2026, 1, 1),
            LocalDate.of(2026, 3, 31), "80.00", "q1");
        LiquidazionePeriodicaIva q2 = liquidazione(LocalDate.of(2026, 4, 1),
            LocalDate.of(2026, 6, 30), "60.00", "q2");
        liquidazioni.saveAllAndFlush(List.of(q1, q2));

        MovimentoF24Repository movimenti = mock(MovimentoF24Repository.class);
        when(movimenti.findAllByCodiceTributoAndAnnoRiferimentoAndStato(
            anyString(), eq(2026), eq(StatoMovimentoF24.VALIDATO))).thenReturn(List.of());
        GestioneF24AnnualeService service = new GestioneF24AnnualeService(
            differimenti, annuali, proposte, movimenti, liquidazioni, configurazioni, new ObjectMapper());

        DifferimentoIvaResponse first = service.registraDifferimento(q1.getId());
        assertEquals("DIFFERITO", first.stato());
        assertEquals(new BigDecimal("80.00"), first.importoPeriodo());
        assertEquals(new BigDecimal("80.00"), first.importoAggregato());
        assertEquals(new BigDecimal("0.00"), first.importoDaVersare());

        DifferimentoIvaResponse second = service.registraDifferimento(q2.getId());
        assertEquals("DA_VERSARE", second.stato());
        assertEquals(new BigDecimal("140.00"), second.importoDaVersare());
        assertEquals(LocalDate.of(2026, 8, 17), second.scadenza());

        entityManager.flush();
        entityManager.clear();
        IvaDifferimentoTrimestrale persistedQ1 = differimenti.findByLiquidazioneId(q1.getId()).orElseThrow();
        IvaDifferimentoTrimestrale persistedQ2 = differimenti.findByLiquidazioneId(q2.getId()).orElseThrow();
        assertEquals("ASSORBITO", persistedQ1.getStato());
        assertEquals(q2.getId(), persistedQ1.getLiquidazioneRiscossione().getId());
        assertEquals("DA_VERSARE", persistedQ2.getStato());
        assertEquals(new BigDecimal("140.00"), persistedQ2.getImportoAggregato());
        assertEquals(new BigDecimal("140.00"), persistedQ2.getImportoDaVersare());
        assertEquals("[1,2]", persistedQ2.getLiquidazioniOrigineJson());
        assertEquals(64, persistedQ2.getHashSnapshot().length());
    }

    private LiquidazionePeriodicaIva liquidazione(LocalDate dal, LocalDate al, String importo, String snapshot) {
        LiquidazionePeriodicaIva value = new LiquidazionePeriodicaIva();
        value.setDal(dal);
        value.setAl(al);
        value.setPeriodicita(PeriodicitaIva.TRIMESTRALE);
        value.setStato(StatoLiquidazionePeriodicaIva.CONFERMATA);
        value.setCreditoPrecedente(BigDecimal.ZERO);
        value.setSaldo(new BigDecimal(importo));
        value.setImportoDaVersare(new BigDecimal(importo));
        value.setCreditoDaRiportare(BigDecimal.ZERO);
        value.setDatiSnapshot("{\"scenario\":\"" + snapshot + "\"}");
        value.setCreataDa("test-h2");
        value.setConfermataDa("test-h2");
        value.setConfermataIl(Instant.now());
        return value;
    }
}
