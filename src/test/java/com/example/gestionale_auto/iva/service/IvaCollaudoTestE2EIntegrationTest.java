package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.iva.dto.*;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.*;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import com.example.gestionale_auto.repository.MovimentoRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:iva-collaudo-full;MODE=MySQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS gestionale_auto",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class IvaCollaudoTestE2EIntegrationTest {
    private static final LocalDate DAL = LocalDate.of(2026, 7, 1);
    private static final LocalDate AL = LocalDate.of(2026, 9, 30);
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    @Autowired private DocumentoAmministrativoRepository documenti;
    @Autowired private AutoRepository autoRepository;
    @Autowired private MovimentoRepository movimenti;
    @Autowired private ConfigurazioneIvaRepository configurazioni;
    @Autowired private RegimeIvaVeicoloRepository regimiVeicoli;
    @Autowired private RegistrazioneIvaRepository registrazioni;
    @Autowired private EventoRegistrazioneIvaRepository eventiRegistrazione;
    @Autowired private OperazioneMargineIvaRepository operazioniMargine;
    @Autowired private EventoOperazioneMargineIvaRepository eventiMargine;
    @Autowired private LiquidazioneMargineGlobaleRepository liquidazioniMargine;
    @Autowired private LiquidazionePeriodicaIvaRepository liquidazioniPeriodiche;
    @Autowired private MovimentoF24Repository movimentiF24;
    @Autowired private EsempioApprendimentoIvaRepository esempi;
    @Autowired private PrimaNotaRepository primeNote;

    private ObjectMapper mapper;
    private ProtocolloIvaService protocolli;
    private RegistrazioneIvaService registrazioneService;
    private OperazioniMargineIvaService operazioniService;
    private MargineGlobaleService calcoliMargine;
    private LiquidazioneMargineGlobaleService liquidazioneMargineService;
    private RegistroIvaService registroService;
    private LiquidazionePeriodicaIvaService liquidazioneIvaService;
    private MovimentoF24Service f24Service;
    private TestDocumentCleanupService cleanupService;
    private ApprovazioneAggregataIvaService approvazioneAggregataService;

    @BeforeEach
    void inizializzaServiziEVerificaDatabasePulito() {
        assertEquals(0, documenti.count(), "H2 deve iniziare senza documenti preesistenti");
        assertEquals(0, autoRepository.count());
        assertEquals(0, regimiVeicoli.count());
        assertEquals(0, configurazioni.count());
        assertEquals(0, registrazioni.count());
        assertEquals(0, eventiRegistrazione.count());
        assertEquals(0, operazioniMargine.count());
        assertEquals(0, eventiMargine.count());
        assertEquals(0, liquidazioniMargine.count());
        assertEquals(0, liquidazioniPeriodiche.count());
        assertEquals(0, movimentiF24.count());
        assertEquals(0, esempi.count());
        assertEquals(0, primeNote.count());

        mapper = new ObjectMapper().findAndRegisterModules();
        protocolli = new ProtocolloIvaService(configurazioni, registrazioni, operazioniMargine);
        registrazioneService = new RegistrazioneIvaService(documenti, registrazioni, mapper,
            eventiRegistrazione, liquidazioniPeriodiche, operazioniMargine, movimentiF24,
            primeNote, liquidazioniMargine);
        ReflectionTestUtils.setField(registrazioneService, "protocolli", protocolli);
        approvazioneAggregataService = new ApprovazioneAggregataIvaService(documenti, mapper);
        ReflectionTestUtils.setField(approvazioneAggregataService, "enabled", true);
        ReflectionTestUtils.setField(approvazioneAggregataService, "isolated", true);
        ReflectionTestUtils.setField(registrazioneService, "approvazioneAggregataIvaService", approvazioneAggregataService);

        operazioniService = new OperazioniMargineIvaService(operazioniMargine, eventiMargine,
            autoRepository, documenti, regimiVeicoli, configurazioni, liquidazioniMargine, mapper);
        ReflectionTestUtils.setField(operazioniService, "protocolli", protocolli);

        calcoliMargine = new MargineGlobaleService(configurazioni, operazioniMargine);
        liquidazioneMargineService = new LiquidazioneMargineGlobaleService(
            liquidazioniMargine, operazioniMargine, calcoliMargine, mapper);
        registroService = new RegistroIvaService(registrazioni);
        liquidazioneIvaService = new LiquidazionePeriodicaIvaService(documenti,
            liquidazioniPeriodiche, liquidazioniMargine, registrazioni, operazioniMargine,
            configurazioni, registroService, mapper);
        f24Service = new MovimentoF24Service(movimentiF24, liquidazioniPeriodiche);
        ReflectionTestUtils.setField(liquidazioneIvaService, "approvazioneAggregataIvaService", approvazioneAggregataService);
        cleanupService = new TestDocumentCleanupService(documenti, registrazioni,
            operazioniMargine, primeNote, mapper);
    }

    @Test
    void esegueScenarioTestCompletoSuH2ConRollbackEVerificaDelleBarriere() {
        ConfigurazioneIva config = new ConfigurazioneIva();
        config.setId(1L);
        config.setRegimeFiscale(ConfigurazioneIva.RegimeFiscale.MARGINE);
        config.setMetodoMargine(MetodoMargine.GLOBALE);
        config.setPeriodicita(PeriodicitaIva.TRIMESTRALE);
        config.setRegimeVersamentoTrimestrale(RegimeVersamentoTrimestrale.OPZIONE_ART7_DPR542);
        config.setStato(StatoConfigurazioneIva.CONFERMATA);
        config.setValidaDal(DAL);
        configurazioni.saveAndFlush(config);

        DocumentoAmministrativo acquistoN5 = documento(DocumentoAmministrativo.Tipo.ATTO_ACQUISTO,
            "TEST-N5-ACQUISTO-001", LocalDate.of(2026, 7, 10), "3600.00", "0.00", "3600.00", true, "TEST123");
        DocumentoAmministrativo riparazione = documento(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,
            "TEST-RIPARAZIONE-001", LocalDate.of(2026, 8, 3), "245.90", "54.10", "300.00", false, "TEST123");
        DocumentoAmministrativo venditaN5 = documento(DocumentoAmministrativo.Tipo.ATTO_VENDITA,
            "TEST-N5-VENDITA-001", LocalDate.of(2026, 9, 15), "5000.00", "0.00", "5000.00", true, "TEST123");
        DocumentoAmministrativo subito = documento(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,
            "TEST-SUBITO-001", LocalDate.of(2026, 7, 12), "100.00", "22.00", "122.00", false, null);
        DocumentoAmministrativo commercialista = documento(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,
            "TEST-COMMERCIALISTA-001", LocalDate.of(2026, 8, 12), "200.00", "44.00", "244.00", false, null);
        DocumentoAmministrativo carburante = documento(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,
            "TEST-CARBURANTE-001", LocalDate.of(2026, 9, 12), "100.00", "22.00", "122.00", false, null);

        Auto auto = new Auto();
        auto.setMarca("TEST");
        auto.setModello("VEICOLO N5");
        auto.setTarga("TEST123");
        auto.setNumeroTelaio("TESTVIN00000000001");
        auto.setDataAcquisto(acquistoN5.getDataDocumento());
        auto.setStato(Auto.StatoAuto.Disponibile);
        auto = autoRepository.saveAndFlush(auto);

        GestioneIvaService gestioneIva = new GestioneIvaService(
            configurazioni, regimiVeicoli, autoRepository, documenti);
        RegimeIvaVeicoloResponse regime = gestioneIva.salvaRegimeVeicolo(auto.getId(),
            new RegimeIvaVeicoloRequest(ProvenienzaAcquisto.PRIVATO, TrattamentoIva.REGIME_MARGINE,
                MetodoMargine.GLOBALE, StatoVerificaIva.VALIDATO, acquistoN5.getId(),
                "TEST-N5-ACQUISTO-001", "Fixture sintetica H2; non è una decisione fiscale reale."));
        assertEquals(StatoVerificaIva.VALIDATO, regime.statoVerifica());

        CampioneT3Service campione = new CampioneT3Service(documenti, autoRepository,
            movimenti, mapper, esempi);
        Map<String,Object> confermaCampione = Map.of(
            "veicoloId", auto.getId(),
            "confermaVeicoloManuale", false,
            "ruoloPratica", "ACQUISTO",
            "provenienzaVerificata", true,
            "mancataDetrazioneDocumentata", true,
            "classificazione", "ACQUISTO_VEICOLO_MARGINE",
            "trattamento", "REGIME_MARGINE",
            "motivazione", "TEST: attestazioni sintetiche per collaudo isolato"
        );
        Map<String,Object> appreso = campione.conferma(acquistoN5.getId(), confermaCampione, "admin");
        assertEquals(false, appreso.get("applicato"));
        assertEquals(false, appreso.get("idempotente"));
        assertEquals(1, esempi.count());
        assertEquals(true, campione.conferma(acquistoN5.getId(), confermaCampione, "admin").get("idempotente"));
        assertEquals(1, esempi.count(), "La conferma ripetuta deve essere idempotente");

        approvaPeriodoTest(DAL, AL, "TEST approvazione iniziale prima delle validazioni");
        RegistrazioneIvaResponse regAcquistoN5 = validaRiga(acquistoN5, TrattamentoRigaIva.REGIME_MARGINE, ZERO);
        RegistrazioneIvaResponse regRiparazione = validaRiga(riparazione, TrattamentoRigaIva.REGIME_MARGINE, ZERO);
        RegistrazioneIvaResponse regVenditaN5 = validaRiga(venditaN5, TrattamentoRigaIva.REGIME_MARGINE, null);
        RegistrazioneIvaResponse regSubito = validaRiga(subito, TrattamentoRigaIva.ORDINARIO, new BigDecimal("100.00"));
        RegistrazioneIvaResponse regCommercialista = validaRiga(commercialista, TrattamentoRigaIva.ORDINARIO, new BigDecimal("100.00"));
        RegistrazioneIvaResponse regCarburante = validaRiga(carburante, TrattamentoRigaIva.ORDINARIO, new BigDecimal("40.00"));

        assertEquals("ACQUISTI", regAcquistoN5.registroProtocollo());
        assertEquals(1L, regAcquistoN5.numeroProtocollo());
        assertEquals(2L, regRiparazione.numeroProtocollo());
        assertEquals(3L, regSubito.numeroProtocollo());
        assertEquals(4L, regCommercialista.numeroProtocollo());
        assertEquals(5L, regCarburante.numeroProtocollo());
        assertEquals("VENDITE", regVenditaN5.registroProtocollo());
        assertEquals(1L, regVenditaN5.numeroProtocollo());
        assertEquals(TrattamentoRigaIva.ORDINARIO, regCarburante.righe().get(0).trattamento());
        assertEquals(new BigDecimal("40.00"), regCarburante.righe().get(0).percentualeDetraibilita());

        assertEquals(regSubito.id(), registrazioneService.creaBozzaDaDocumento(subito.getId()).id(),
            "La seconda creazione sullo stesso documento non deve duplicare la registrazione");

        Auto autoVenduta = autoRepository.findById(auto.getId()).orElseThrow();
        autoVenduta.setStato(Auto.StatoAuto.Venduta);
        autoRepository.saveAndFlush(autoVenduta);

        OperazioneMargineIvaResponse opAcquisto = validaOperazione(auto, acquistoN5,
            TipoOperazioneMargineIva.ACQUISTO, "3600.00", null);
        OperazioneMargineIvaResponse opRiparazione = validaOperazione(auto, riparazione,
            TipoOperazioneMargineIva.RIPARAZIONE, "300.00", null);
        OperazioneMargineIvaResponse opVendita = validaOperazione(autoVenduta, venditaN5,
            TipoOperazioneMargineIva.VENDITA, "5000.00", new BigDecimal("22.00"));
        assertEquals(1L, opAcquisto.numeroProtocollo());
        assertEquals(2L, opRiparazione.numeroProtocollo());
        assertEquals(3L, opVendita.numeroProtocollo());

        DocumentoAmministrativo daAnnullare = documento(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,
            "TEST-ANNULLA-001", LocalDate.of(2026, 7, 25), "100.00", "22.00", "122.00", false, null);
        RegistrazioneIvaResponse bozzaAnnullata = registrazioneService.creaBozzaDaDocumento(daAnnullare.getId());
        assertEquals(StatoRegistrazioneIva.ANNULLATA,
            registrazioneService.annulla(bozzaAnnullata.id(), "TEST annullamento bozza").stato());

        Long autoIdPerTestDuplicato = auto.getId();
        assertThrows(ResponseStatusException.class, () -> operazioniService.crea(
            new OperazioneMargineIvaRequest(autoIdPerTestDuplicato, acquistoN5.getId(),
                TipoOperazioneMargineIva.ACQUISTO, new BigDecimal("3600.00"), null,
                "TEST-DUPLICATO", "TEST duplicato operazione acquisto")));

        DocumentoAmministrativo accessoriaTest = documento(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,
            "TEST-ACCESSORIA-STORNO-001", LocalDate.of(2026, 8, 20), "40.98", "9.02", "50.00", false, "TEST123");
        OperazioneMargineIvaResponse accessoria = operazioniService.crea(
            new OperazioneMargineIvaRequest(auto.getId(), accessoriaTest.getId(),
                TipoOperazioneMargineIva.SPESA_ACCESSORIA, new BigDecimal("50.00"), null,
                "TEST-RIGA-ACCESSORIA", "TEST accessoria da stornare"));
        assertEquals(StatoOperazioneMargineIva.DA_VERIFICARE, accessoria.stato());
        assertEquals(StatoOperazioneMargineIva.STORNATA,
            operazioniService.storna(accessoria.id(), "TEST storno operazione duplicata").stato());

        // La creazione di nuovi documenti TEST invalida l'hash precedente: approvare di nuovo il perimetro completo.
        approvaPeriodoTest(DAL, AL, "TEST riapprovazione dopo aggiunta documento accessorio");
        RegistroIvaRiepilogoResponse registro = registroService.registro(DAL, AL);
        assertEquals(new BigDecimal("400.00"), registro.baseDocumentiAcquistoNonMargine());
        assertEquals(new BigDecimal("88.00"), registro.impostaAcquisti());
        assertEquals(new BigDecimal("74.80"), registro.impostaDetraibile());
        assertEquals(6, registro.righe().size());

        LiquidazioneMargineGlobaleSalvataResponse bozzaMargine = liquidazioneMargineService.creaBozza(
            new CreaLiquidazioneMargineGlobaleRequest(DAL, AL, ZERO));
        assertEquals(StatoLiquidazioneMargineGlobale.BOZZA, bozzaMargine.stato());
        assertEquals(new BigDecimal("1100.00"), bozzaMargine.prospetto().margineDelPeriodo());
        assertThrows(ResponseStatusException.class, () -> liquidazioneMargineService.creaBozza(
            new CreaLiquidazioneMargineGlobaleRequest(DAL, AL, ZERO)));
        LiquidazioneMargineGlobaleSalvataResponse chiusuraMargine = liquidazioneMargineService.conferma(bozzaMargine.id());
        assertEquals(StatoLiquidazioneMargineGlobale.CONFERMATA, chiusuraMargine.stato());
        assertEquals(new BigDecimal("198.36"), chiusuraMargine.prospetto().ivaMargineTotale());

        LiquidazionePeriodicaIvaSalvataResponse bozzaIva = liquidazioneIvaService.creaBozza(
            new CreaLiquidazionePeriodicaIvaRequest(DAL, AL, new BigDecimal("50.00")));
        assertEquals(StatoLiquidazionePeriodicaIva.BOZZA, bozzaIva.stato());
        assertEquals(new BigDecimal("198.36"), bozzaIva.prospetto().ivaMargine());
        assertEquals(new BigDecimal("74.80"), bozzaIva.prospetto().ivaDetraibile());
        assertEquals(new BigDecimal("50.00"), bozzaIva.prospetto().creditoPrecedente());
        assertEquals(new BigDecimal("73.56"), bozzaIva.prospetto().saldo());
        assertThrows(ResponseStatusException.class, () -> liquidazioneIvaService.creaBozza(
            new CreaLiquidazionePeriodicaIvaRequest(DAL, AL, new BigDecimal("50.00"))));

        LiquidazionePeriodicaIvaSalvataResponse chiusuraIva = liquidazioneIvaService.conferma(bozzaIva.id());
        assertEquals(StatoLiquidazionePeriodicaIva.CONFERMATA, chiusuraIva.stato());
        MovimentoF24Response f24 = f24Service.crea(new CreaMovimentoF24Request(
            LocalDate.of(2026, 11, 16), "TEST-F24-T3-2026", "6033", 2026,
            new BigDecimal("74.30"), ZERO, chiusuraIva.id(),
            "TEST- F24 sintetico: base 73,56 + 1% 0,74"));
        assertEquals(StatoMovimentoF24.DA_VERIFICARE, f24.stato());
        assertEquals("6033", f24.codiceTributo());
        assertEquals(StatoMovimentoF24.ANNULLATO,
            f24Service.annullaSoloTest(f24.id(), "TEST pulizia F24 non trasmesso").stato());

        DocumentoAmministrativo daStornare = documento(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,
            "TEST-STORNA-001", LocalDate.of(2026, 10, 5), "100.00", "22.00", "122.00", false, null);
        approvaPeriodoTest(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31),
            "TEST approvazione per documento propedeutico allo storno");
        RegistrazioneIvaResponse bozzaDaStornare = registrazioneService.creaBozzaDaDocumento(daStornare.getId());
        RegistrazioneIvaResponse classificata = aggiornaRiga(bozzaDaStornare, TrattamentoRigaIva.ORDINARIO,
            new BigDecimal("100.00"), RegistrazioneIva.Direzione.ACQUISTO);
        RegistrazioneIvaResponse validataDaStornare = registrazioneService.valida(
            classificata.id(), "TEST validazione propedeutica allo storno");
        assertEquals(StatoRegistrazioneIva.STORNATA,
            registrazioneService.storna(validataDaStornare.id(), "TEST storno registrazione").stato());

        DocumentoAmministrativo senzaApprovazioneAggregata = documento(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,
            "TEST-AGGREGATO-NON-APPROVATO-001", LocalDate.of(2026, 10, 12), "100.00", "22.00", "122.00", false, null);
        try {
            ObjectNode snapshotNonApprovato = (ObjectNode) mapper.readTree(senzaApprovazioneAggregata.getDatiEstratti());
            snapshotNonApprovato.put("liquidazioneAggregataApprovata", false);
            senzaApprovazioneAggregata.setDatiEstratti(mapper.writeValueAsString(snapshotNonApprovato));
            documenti.saveAndFlush(senzaApprovazioneAggregata);
        } catch (Exception e) {
            throw new IllegalStateException("Fixture TEST non serializzabile", e);
        }
        RegistrazioneIvaResponse bozzaNonApprovata =
            registrazioneService.creaBozzaDaDocumento(senzaApprovazioneAggregata.getId());
        RegistrazioneIvaResponse classificataNonApprovata = aggiornaRiga(bozzaNonApprovata,
            TrattamentoRigaIva.ORDINARIO, new BigDecimal("100.00"), RegistrazioneIva.Direzione.ACQUISTO);
        assertThrows(ResponseStatusException.class,
            () -> registrazioneService.valida(classificataNonApprovata.id(), "TEST gate approvazione aggregata"));
        assertEquals(StatoRegistrazioneIva.ANNULLATA,
            registrazioneService.annulla(classificataNonApprovata.id(), "TEST annulla dopo blocco gate").stato());

        assertEquals("ARCHIVIATO", cleanupService.archiviaDocumentoTest(senzaApprovazioneAggregata.getId(),
            "TEST documento non approvato e annullato").get("stato"));
        assertEquals("ARCHIVIATO", cleanupService.archiviaDocumentoTest(daAnnullare.getId(),
            "TEST documento con registrazione annullata").get("stato"));
        assertEquals("ARCHIVIATO", cleanupService.archiviaDocumentoTest(daStornare.getId(),
            "TEST documento con registrazione stornata").get("stato"));
        DocumentoAmministrativo orfano = documento(DocumentoAmministrativo.Tipo.ALTRO,
            "TEST-ORFANO-001", LocalDate.of(2026, 10, 8), "0.00", "0.00", "0.00", false, null);
        DocumentoAmministrativo tardivo = documento(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO,
            "TEST-PERIODO-CHIUSO-001", LocalDate.of(2026, 8, 30), "100.00", "22.00", "122.00", false, null);
        assertThrows(ResponseStatusException.class,
            () -> registrazioneService.creaBozzaDaDocumento(tardivo.getId()),
            "La liquidazione confermata deve bloccare nuove registrazioni retroattive nel trimestre");

        Map<String, Object> cleanupPreview = cleanupService.anteprimaCleanup();
        @SuppressWarnings("unchecked")
        Map<String, Object> cleanupCounts = (Map<String, Object>) cleanupPreview.get("conteggi");
        @SuppressWarnings("unchecked")
        List<Long> cleanupIds = (List<Long>) cleanupPreview.get("documentoIdsEleggibili");
        assertEquals(12, cleanupCounts.get("documentiTestTotali"));
        assertTrue(((Number) cleanupCounts.get("bloccati")).longValue() > 0,
            "Le fatture TEST con registrazioni ancora valide devono restare bloccate");
        assertTrue(cleanupIds.contains(orfano.getId()));
        Map<String, Object> cleanupResult = cleanupService.archiviaBatchTest(Map.of(
            "documentoIds", cleanupIds, "snapshotHash", cleanupPreview.get("snapshotHash"),
            "motivo", "TEST cleanup batch con preview/hash"));
        assertEquals(cleanupIds.size(), cleanupResult.get("archiviati"));
        assertEquals("ARCHIVIATO", documenti.findById(orfano.getId()).orElseThrow().getStato().name());
        assertEquals("REGISTRATO", cleanupService.ripristinaDocumentoTest(orfano.getId(),
            "TEST verifica ripristino reversibile").get("stato"));

        assertEquals(6, registrazioni.findAllByStatoAndDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(
            StatoRegistrazioneIva.VALIDATA, DAL, AL).size());
        assertEquals(3, operazioniMargine.findAllByStatoAndDataOperazioneBetweenOrderByDataOperazioneAscIdAsc(
            StatoOperazioneMargineIva.VALIDATA, DAL, AL).size());
        assertEquals(12, documenti.count(), "Seeding H2: solo 12 documenti sintetici TEST-");
        assertTrue(documenti.findAll().stream().allMatch(d -> d.getNumeroDocumento() != null
            && d.getNumeroDocumento().startsWith("TEST-")), "Nessun documento reale può entrare nella fixture");
        assertEquals(1, autoRepository.count());
        assertEquals(1, regimiVeicoli.count());
        assertEquals(1, configurazioni.count());
        assertEquals(9, registrazioni.count());
        assertTrue(eventiRegistrazione.count() > 0);
        assertEquals(4, operazioniMargine.count());
        assertTrue(eventiMargine.count() > 0);
        assertEquals(1, liquidazioniPeriodiche.count());
        assertEquals(1, liquidazioniMargine.count());
        assertEquals(1, esempi.count());
        assertEquals(1, movimentiF24.count());
        assertEquals(0, primeNote.count(), "Il collaudo IVA TEST non deve generare prima nota contabile");
    }

    private void approvaPeriodoTest(LocalDate dal, LocalDate al, String motivo) {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken("admin", "n/a", List.of()));
        try {
            Map<String, Object> preview = approvazioneAggregataService.anteprima(dal, al);
            approvazioneAggregataService.approva(Map.of(
                "dal", dal.toString(), "al", al.toString(),
                "documentoIds", preview.get("documentoIds"),
                "snapshotHash", preview.get("snapshotHash"), "versioneContratto", "2026-12-27.26",
                "ttlMinuti", 60, "motivo", motivo));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private DocumentoAmministrativo documento(DocumentoAmministrativo.Tipo tipo, String numero,
            LocalDate data, String imponibile, String imposta, String totale, boolean n5, String targa) {
        DocumentoAmministrativo d = new DocumentoAmministrativo();
        d.setTipo(tipo);
        d.setStato(DocumentoAmministrativo.Stato.REGISTRATO);
        d.setNumeroDocumento(numero);
        d.setDataDocumento(data);
        d.setValuta("EUR");
        d.setImponibile(new BigDecimal(imponibile));
        d.setImposta(new BigDecimal(imposta));
        d.setTotale(new BigDecimal(totale));
        d.setDescrizione("TEST- collaudo sintetico " + numero);
        String nature = n5 ? "\"N5\"" : "null";
        String aliquota = n5 ? "\"0.00\"" : "\"22.00\"";
        String snapshot = "{\"liquidazioneAggregataApprovata\":true,"
            + "\"campiDocumento\":{\"tipoDocumento\":\"TD01\"},"
            + (targa == null ? "" : "\"targa\":\"" + targa + "\",")
            + "\"riepiloghiIva\":[{\"aliquotaIva\":" + aliquota + ",\"natura\":" + nature
            + ",\"imponibile\":\"" + imponibile + "\",\"imposta\":\"" + imposta
            + "\",\"esigibilitaIva\":\"I\"}]}";
        d.setDatiEstratti(snapshot);
        return documenti.saveAndFlush(d);
    }

    private RegistrazioneIvaResponse validaRiga(DocumentoAmministrativo documento,
            TrattamentoRigaIva trattamento, BigDecimal detraibilita) {
        RegistrazioneIvaResponse bozza = registrazioneService.creaBozzaDaDocumento(documento.getId());
        return registrazioneService.valida(
            aggiornaRiga(bozza, trattamento, detraibilita, bozza.direzione()).id(),
            "TEST classificazione riga per riga e validazione isolata");
    }

    private RegistrazioneIvaResponse aggiornaRiga(RegistrazioneIvaResponse bozza,
            TrattamentoRigaIva trattamento, BigDecimal detraibilita, RegistrazioneIva.Direzione direzione) {
        RigaRegistrazioneIvaResponse r = bozza.righe().get(0);
        RigaRegistrazioneIvaRequest row = new RigaRegistrazioneIvaRequest(
            r.id(), r.numeroRiga(), r.aliquotaIva(), r.natura(), r.imponibile(), r.imposta(),
            r.esigibilitaIva(), r.riferimentoNormativo(), trattamento, detraibilita);
        return registrazioneService.aggiorna(bozza.id(),
            new AggiornaRegistrazioneIvaRequest(bozza.dataRegistrazione(), direzione,
                List.of(row), "TEST classificazione esplicita riga " + r.numeroRiga()));
    }

    private OperazioneMargineIvaResponse validaOperazione(Auto auto, DocumentoAmministrativo documento,
            TipoOperazioneMargineIva tipo, String importo, BigDecimal aliquota) {
        OperazioneMargineIvaResponse bozza = operazioniService.crea(new OperazioneMargineIvaRequest(
            auto.getId(), documento.getId(), tipo, new BigDecimal(importo), aliquota,
            "TEST-" + tipo, "TEST collegamento documentale"));
        return operazioniService.valida(bozza.id(), "TEST validazione operazione margine");
    }

    @AfterTransaction
    void verificaRollbackCompletoNessunDatoResiduo() {
        assertEquals(0, documenti.count(), "Rollback H2: nessun documento TEST residuo");
        assertEquals(0, autoRepository.count(), "Rollback H2: nessun veicolo TEST residuo");
        assertEquals(0, regimiVeicoli.count(), "Rollback H2: nessun regime veicolo TEST residuo");
        assertEquals(0, configurazioni.count(), "Rollback H2: nessuna configurazione TEST residua");
        assertEquals(0, registrazioni.count(), "Rollback H2: nessuna registrazione residua");
        assertEquals(0, eventiRegistrazione.count(), "Rollback H2: nessun evento registrazione residuo");
        assertEquals(0, operazioniMargine.count(), "Rollback H2: nessuna operazione margine residua");
        assertEquals(0, eventiMargine.count(), "Rollback H2: nessun evento margine residuo");
        assertEquals(0, liquidazioniMargine.count(), "Rollback H2: nessuna chiusura margine residua");
        assertEquals(0, liquidazioniPeriodiche.count(), "Rollback H2: nessuna liquidazione IVA residua");
        assertEquals(0, movimentiF24.count(), "Rollback H2: nessun F24 TEST residuo");
        assertEquals(0, esempi.count(), "Rollback H2: nessun esempio di apprendimento residuo");
        assertEquals(0, primeNote.count(), "Rollback H2: nessuna prima nota residua");
    }
}
