package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.iva.dto.CreaMovimentoF24Request;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.LiquidazionePeriodicaIvaRepository;
import com.example.gestionale_auto.iva.repository.MovimentoF24Repository;
import com.example.gestionale_auto.iva.repository.PropostaF24IvaRepository;
import com.example.gestionale_auto.iva.repository.ConfigurazioneIvaRepository;
import org.springframework.test.util.ReflectionTestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MovimentoF24ServiceTest {
    @Mock private MovimentoF24Repository movimenti;
    @Mock private LiquidazionePeriodicaIvaRepository liquidazioni;
    private MovimentoF24Service service;

    @BeforeEach
    void setUp() {
        service = new MovimentoF24Service(movimenti, liquidazioni);
    }

    @Test
    void creaMovimentoCollegatoSoloAUnaLiquidazioneConfermata() {
        LiquidazionePeriodicaIva liquidazione = new LiquidazionePeriodicaIva();
        liquidazione.setId(7L);
        liquidazione.setDal(LocalDate.of(2026, 1, 1));
        liquidazione.setAl(LocalDate.of(2026, 1, 31));
        liquidazione.setStato(StatoLiquidazionePeriodicaIva.CONFERMATA);
        when(liquidazioni.findById(7L)).thenReturn(Optional.of(liquidazione));
        when(movimenti.save(any(MovimentoF24.class))).thenAnswer(invocation -> {
            MovimentoF24 entity = invocation.getArgument(0);
            entity.setId(3L);
            return entity;
        });

        var response = service.crea(new CreaMovimentoF24Request(
            LocalDate.of(2026, 2, 16), "PROT-123", "6001", 2026,
            new BigDecimal("120.00"), new BigDecimal("20.00"), 7L, "Pagamento IVA"));

        assertEquals(3L, response.id());
        assertEquals(new BigDecimal("100.00"), response.saldoNetto());
        assertEquals(7L, response.liquidazioneId());
        assertEquals(StatoMovimentoF24.DA_VERIFICARE, response.stato());
    }

    @Test
    void rifiutaCollegamentoAUnaLiquidazioneNonConfermata() {
        LiquidazionePeriodicaIva liquidazione = new LiquidazionePeriodicaIva();
        liquidazione.setId(7L);
        liquidazione.setStato(StatoLiquidazionePeriodicaIva.BOZZA);
        when(liquidazioni.findById(7L)).thenReturn(Optional.of(liquidazione));

        assertThrows(ResponseStatusException.class, () -> service.crea(new CreaMovimentoF24Request(
            LocalDate.of(2026, 2, 16), null, "6001", 2026,
            new BigDecimal("120.00"), BigDecimal.ZERO, 7L, null)));
        verify(movimenti, never()).save(any());
    }

    @Test
    void nonConsenteMovimentoSenzaImporti() {
        assertThrows(ResponseStatusException.class, () -> service.crea(new CreaMovimentoF24Request(
            LocalDate.of(2026, 2, 16), null, "6001", 2026,
            BigDecimal.ZERO, BigDecimal.ZERO, null, null)));
    }

    @Test
    void validaSoloMovimentiInVerifica() {
        MovimentoF24 movimento = new MovimentoF24();
        movimento.setId(5L);
        movimento.setStato(StatoMovimentoF24.DA_VERIFICARE);
        movimento.setDataPagamento(LocalDate.of(2026, 2, 16));
        movimento.setCodiceTributo("6001");
        movimento.setAnnoRiferimento(2026);
        movimento.setImportoDebito(new BigDecimal("100.00"));
        movimento.setImportoCredito(BigDecimal.ZERO);
        when(movimenti.findById(5L)).thenReturn(Optional.of(movimento));
        when(movimenti.save(movimento)).thenReturn(movimento);

        var response = service.valida(5L);

        assertEquals(StatoMovimentoF24.VALIDATO, response.stato());
        assertNotNull(response.validatoIl());
    }
    @Test
    void bloccaPropostaSeConfigurazioneTrimestraleManca() {
        PropostaF24IvaRepository proposte = mock(PropostaF24IvaRepository.class);
        ReflectionTestUtils.setField(service, "proposte", proposte);
        LiquidazionePeriodicaIva q1 = liquidazioneTrimestrale(10L, LocalDate.of(2026, 1, 1),
            LocalDate.of(2026, 3, 31), new BigDecimal("150.00"));
        when(liquidazioni.findById(10L)).thenReturn(Optional.of(q1));

        assertThrows(ResponseStatusException.class, () -> service.generaPropostaDaLiquidazione(10L));
        verify(proposte, never()).save(any());
    }

    @Test
    void generaPropostaF24Q1ConCodice6031InteressiSeparatiEIdempotenza() throws Exception {
        LiquidazionePeriodicaIva liquidazione = new LiquidazionePeriodicaIva();
        liquidazione.setId(7L);
        liquidazione.setDal(LocalDate.of(2026, 1, 1));
        liquidazione.setAl(LocalDate.of(2026, 3, 31));
        liquidazione.setPeriodicita(PeriodicitaIva.TRIMESTRALE);
        liquidazione.setStato(StatoLiquidazionePeriodicaIva.CONFERMATA);
        liquidazione.setImportoDaVersare(new BigDecimal("150.00"));
        liquidazione.setDatiSnapshot("{\"saldo\":150}");
        ConfigurazioneIvaRepository configurazioni = mock(ConfigurazioneIvaRepository.class);
        ConfigurazioneIva config = new ConfigurazioneIva();
        config.setStato(StatoConfigurazioneIva.CONFERMATA);
        config.setPeriodicita(PeriodicitaIva.TRIMESTRALE);
        config.setRegimeVersamentoTrimestrale(RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542);
        when(configurazioni.findById(1L)).thenReturn(Optional.of(config));
        ReflectionTestUtils.setField(service, "configurazioni", configurazioni);
        when(liquidazioni.findById(7L)).thenReturn(Optional.of(liquidazione));
        PropostaF24IvaRepository proposte = mock(PropostaF24IvaRepository.class);
        String hash = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
            .digest("{\"saldo\":150}".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        String key = "IVA-LIQ-7-" + hash;
        when(proposte.findByChiaveIdempotenza(key)).thenReturn(Optional.empty(), Optional.of(proposta(7L, liquidazione, key)));
        when(proposte.saveAndFlush(any(PropostaF24Iva.class))).thenAnswer(invocation -> {
            PropostaF24Iva saved = invocation.getArgument(0);
            saved.setId(77L);
            return saved;
        });
        ReflectionTestUtils.setField(service, "proposte", proposte);

        var first = service.generaPropostaDaLiquidazione(7L);
        var retry = service.generaPropostaDaLiquidazione(7L);

        assertEquals("6031", first.codiceTributo());
        assertEquals(new BigDecimal("150.00"), first.impostaBase());
        assertEquals(new BigDecimal("1.50"), first.interessi());
        assertEquals(new BigDecimal("151.50"), first.importoTotale());
        assertEquals(LocalDate.of(2026, 5, 18), first.scadenza());
        assertEquals(first.id(), retry.id());
        verify(proposte, times(1)).saveAndFlush(any(PropostaF24Iva.class));
    }

    @Test
    void nonApplicaInteresseUnoPercentoAlRegimeSpecialeArt74() {
        PropostaF24IvaRepository proposte = mock(PropostaF24IvaRepository.class);
        ConfigurazioneIvaRepository configurazioni = mock(ConfigurazioneIvaRepository.class);
        ReflectionTestUtils.setField(service, "proposte", proposte);
        ReflectionTestUtils.setField(service, "configurazioni", configurazioni);
        ConfigurazioneIva configurazione = new ConfigurazioneIva();
        configurazione.setStato(StatoConfigurazioneIva.CONFERMATA);
        configurazione.setPeriodicita(PeriodicitaIva.TRIMESTRALE);
        configurazione.setRegimeVersamentoTrimestrale(RegimeVersamentoTrimestrale.SPECIALE_ART74_COMMA4);
        when(configurazioni.findById(1L)).thenReturn(Optional.of(configurazione));
        LiquidazionePeriodicaIva q1 = liquidazioneTrimestrale(11L, LocalDate.of(2026, 1, 1),
            LocalDate.of(2026, 3, 31), new BigDecimal("150.00"));
        when(liquidazioni.findById(11L)).thenReturn(Optional.of(q1));
        when(proposte.findByChiaveIdempotenza(anyString())).thenReturn(Optional.empty());
        when(proposte.saveAndFlush(any(PropostaF24Iva.class))).thenAnswer(invocation -> {
            PropostaF24Iva value = invocation.getArgument(0);
            value.setId(88L);
            return value;
        });

        var result = service.generaPropostaDaLiquidazione(11L);

        assertEquals(0, result.interessi().compareTo(BigDecimal.ZERO));
        assertEquals(new BigDecimal("150.00"), result.importoTotale());
        verify(proposte).saveAndFlush(any(PropostaF24Iva.class));
    }

    @Test
    void bloccaQ4EImportiSottoSogliaPerNonInventareSaldoAnnualeODifferimento() {
        PropostaF24IvaRepository proposte = mock(PropostaF24IvaRepository.class);
        ReflectionTestUtils.setField(service, "proposte", proposte);
        ConfigurazioneIvaRepository configurazioni = mock(ConfigurazioneIvaRepository.class);
        ConfigurazioneIva config = new ConfigurazioneIva();
        config.setStato(StatoConfigurazioneIva.CONFERMATA);
        config.setPeriodicita(PeriodicitaIva.TRIMESTRALE);
        config.setRegimeVersamentoTrimestrale(RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542);
        when(configurazioni.findById(1L)).thenReturn(Optional.of(config));
        ReflectionTestUtils.setField(service, "configurazioni", configurazioni);
        GestioneF24AnnualeService gestione = mock(GestioneF24AnnualeService.class);
        ReflectionTestUtils.setField(service, "gestioneF24AnnualeService", gestione);
        LiquidazionePeriodicaIva q4 = liquidazioneTrimestrale(8L, LocalDate.of(2026, 10, 1),
            LocalDate.of(2026, 12, 31), new BigDecimal("200.00"));
        when(liquidazioni.findById(8L)).thenReturn(Optional.of(q4));
        assertThrows(ResponseStatusException.class, () -> service.generaPropostaDaLiquidazione(8L));
        LiquidazionePeriodicaIva q1 = liquidazioneTrimestrale(9L, LocalDate.of(2026, 1, 1),
            LocalDate.of(2026, 3, 31), new BigDecimal("100.00"));
        when(liquidazioni.findById(9L)).thenReturn(Optional.of(q1));
        assertThrows(ResponseStatusException.class, () -> service.generaPropostaDaLiquidazione(9L));
        verify(proposte, never()).save(any());
    }

    @Test
    void generaQ4ConCodice6034SoloPerTrimestraleSpecialeArt74() {
        PropostaF24IvaRepository proposte = mock(PropostaF24IvaRepository.class);
        ConfigurazioneIvaRepository configurazioni = mock(ConfigurazioneIvaRepository.class);
        ReflectionTestUtils.setField(service, "proposte", proposte);
        ReflectionTestUtils.setField(service, "configurazioni", configurazioni);
        ConfigurazioneIva configurazione = new ConfigurazioneIva();
        configurazione.setStato(StatoConfigurazioneIva.CONFERMATA);
        configurazione.setPeriodicita(PeriodicitaIva.TRIMESTRALE);
        configurazione.setRegimeVersamentoTrimestrale(RegimeVersamentoTrimestrale.SPECIALE_ART74_COMMA4);
        when(configurazioni.findById(1L)).thenReturn(Optional.of(configurazione));
        GestioneF24AnnualeService gestione = mock(GestioneF24AnnualeService.class);
        when(gestione.verificaAcconto6035Completo(2026)).thenReturn(BigDecimal.ZERO);
        ReflectionTestUtils.setField(service, "gestioneF24AnnualeService", gestione);
        LiquidazionePeriodicaIva q4 = liquidazioneTrimestrale(12L, LocalDate.of(2026, 10, 1),
            LocalDate.of(2026, 12, 31), new BigDecimal("200.00"));
        when(liquidazioni.findById(12L)).thenReturn(Optional.of(q4));
        when(proposte.findByChiaveIdempotenza(anyString())).thenReturn(Optional.empty());
        when(proposte.saveAndFlush(any(PropostaF24Iva.class))).thenAnswer(invocation -> {
            PropostaF24Iva value = invocation.getArgument(0);
            value.setId(99L);
            return value;
        });

        var result = service.generaPropostaDaLiquidazione(12L);

        assertEquals("6034", result.codiceTributo());
        assertEquals(new BigDecimal("0.00"), result.interessi());
        assertEquals(new BigDecimal("200.00"), result.importoTotale());
        assertEquals(BigDecimal.ZERO.setScale(2), result.acconto6035Applicato());
        assertEquals(LocalDate.of(2027, 2, 16), result.scadenza());
    }

    @Test
    void sottraeSolo6035ValidatoDalQ4SpecialePrimaDiProporre6034() {
        PropostaF24IvaRepository proposte = mock(PropostaF24IvaRepository.class);
        ConfigurazioneIvaRepository configurazioni = mock(ConfigurazioneIvaRepository.class);
        ReflectionTestUtils.setField(service, "proposte", proposte);
        ReflectionTestUtils.setField(service, "configurazioni", configurazioni);
        ConfigurazioneIva config = new ConfigurazioneIva();
        config.setStato(StatoConfigurazioneIva.CONFERMATA);
        config.setPeriodicita(PeriodicitaIva.TRIMESTRALE);
        config.setRegimeVersamentoTrimestrale(RegimeVersamentoTrimestrale.SPECIALE_ART74_COMMA4);
        when(configurazioni.findById(1L)).thenReturn(Optional.of(config));
        LiquidazionePeriodicaIva q4 = liquidazioneTrimestrale(13L, LocalDate.of(2026, 10, 1),
            LocalDate.of(2026, 12, 31), new BigDecimal("200.00"));
        when(liquidazioni.findById(13L)).thenReturn(Optional.of(q4));
        GestioneF24AnnualeService gestione = mock(GestioneF24AnnualeService.class);
        when(gestione.verificaAcconto6035Completo(2026)).thenReturn(new BigDecimal("100.00"));
        ReflectionTestUtils.setField(service, "gestioneF24AnnualeService", gestione);
        when(proposte.findByChiaveIdempotenza(anyString())).thenReturn(Optional.empty());
        when(proposte.saveAndFlush(any(PropostaF24Iva.class))).thenAnswer(invocation -> {
            PropostaF24Iva value = invocation.getArgument(0);
            value.setId(101L);
            return value;
        });

        var result = service.generaPropostaDaLiquidazione(13L);

        assertEquals("6034", result.codiceTributo());
        assertEquals(new BigDecimal("100.00"), result.impostaBase());
        assertEquals(new BigDecimal("100.00"), result.importoTotale());
        assertEquals(new BigDecimal("0.00"), result.interessi());
        assertEquals(new BigDecimal("100.00"), result.acconto6035Applicato());
        verify(gestione).verificaAcconto6035Completo(2026);
    }

    @Test
    void blocca6034SeAcconto6035SuperaIlDebitoQ4() {
        PropostaF24IvaRepository proposte = mock(PropostaF24IvaRepository.class);
        ConfigurazioneIvaRepository configurazioni = mock(ConfigurazioneIvaRepository.class);
        ReflectionTestUtils.setField(service, "proposte", proposte);
        ReflectionTestUtils.setField(service, "configurazioni", configurazioni);
        ConfigurazioneIva config = new ConfigurazioneIva();
        config.setStato(StatoConfigurazioneIva.CONFERMATA);
        config.setPeriodicita(PeriodicitaIva.TRIMESTRALE);
        config.setRegimeVersamentoTrimestrale(RegimeVersamentoTrimestrale.SPECIALE_ART74_COMMA4);
        when(configurazioni.findById(1L)).thenReturn(Optional.of(config));
        LiquidazionePeriodicaIva q4 = liquidazioneTrimestrale(14L, LocalDate.of(2026, 10, 1),
            LocalDate.of(2026, 12, 31), new BigDecimal("200.00"));
        when(liquidazioni.findById(14L)).thenReturn(Optional.of(q4));
        GestioneF24AnnualeService gestione = mock(GestioneF24AnnualeService.class);
        when(gestione.verificaAcconto6035Completo(2026)).thenReturn(new BigDecimal("250.00"));
        ReflectionTestUtils.setField(service, "gestioneF24AnnualeService", gestione);

        assertThrows(ResponseStatusException.class, () -> service.generaPropostaDaLiquidazione(14L));
        verify(proposte, never()).save(any());
    }

    private LiquidazionePeriodicaIva liquidazioneTrimestrale(Long id, LocalDate dal, LocalDate al, BigDecimal amount) {
        LiquidazionePeriodicaIva value = new LiquidazionePeriodicaIva();
        value.setId(id);
        value.setDal(dal);
        value.setAl(al);
        value.setPeriodicita(PeriodicitaIva.TRIMESTRALE);
        value.setStato(StatoLiquidazionePeriodicaIva.CONFERMATA);
        value.setImportoDaVersare(amount);
        value.setDatiSnapshot("{}");
        return value;
    }

    private PropostaF24Iva proposta(Long id, LiquidazionePeriodicaIva liquidazione, String key) {
        PropostaF24Iva value = new PropostaF24Iva();
        value.setId(77L);
        value.setLiquidazione(liquidazione);
        value.setChiaveIdempotenza(key);
        value.setCodiceTributo("6031");
        value.setAnnoRiferimento(2026);
        value.setImpostaBase(new BigDecimal("150.00"));
        value.setInteressi(new BigDecimal("1.50"));
        value.setImportoTotale(new BigDecimal("151.50"));
        value.setHashLiquidazione(key.substring(key.lastIndexOf('-') + 1));
        return value;
    }

    @Test
    void bloccaPropostaTrimestraleSeEsisteMovimentoF24NonValidato() {
        PropostaF24IvaRepository proposals = mock(PropostaF24IvaRepository.class);
        ConfigurazioneIvaRepository configRepo = mock(ConfigurazioneIvaRepository.class);
        ReflectionTestUtils.setField(service, "proposte", proposals);
        ReflectionTestUtils.setField(service, "configurazioni", configRepo);
        ConfigurazioneIva config = new ConfigurazioneIva();
        config.setStato(StatoConfigurazioneIva.CONFERMATA); config.setPeriodicita(PeriodicitaIva.TRIMESTRALE);
        config.setRegimeVersamentoTrimestrale(RegimeVersamentoTrimestrale.SPECIALE_ART74_COMMA4);
        when(configRepo.findById(1L)).thenReturn(Optional.of(config));
        LiquidazionePeriodicaIva q1 = liquidazioneTrimestrale(70L, LocalDate.of(2026,1,1),
            LocalDate.of(2026,3,31),new BigDecimal("150.00"));
        when(liquidazioni.findById(70L)).thenReturn(Optional.of(q1));
        MovimentoF24 pending = new MovimentoF24();
        when(proposals.findByChiaveIdempotenza(anyString())).thenReturn(Optional.empty());
        when(movimenti.findAllByCodiceTributoAndAnnoRiferimentoAndStato("6031",2026,StatoMovimentoF24.DA_VERIFICARE))
            .thenReturn(java.util.List.of(pending));
        assertThrows(ResponseStatusException.class,()->service.generaPropostaDaLiquidazione(70L));
        verify(proposals,never()).saveAndFlush(any(PropostaF24Iva.class));
    }

}