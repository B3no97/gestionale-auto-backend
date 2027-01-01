package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.dto.*;
import com.example.gestionale_auto.amministrazione.repository.ImportazioneDocumentaleRepository;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DataJpaTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:importazione-e2e;MODE=MySQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS gestionale_auto",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({CodaImportazioniService.class, ConfermaMassivaImportazioniService.class, ImportazioneDocumentoService.class,
    ImportazioneZipService.class, ImportazioneH2IntegrationTest.Config.class})
class ImportazioneH2IntegrationTest {
    @Autowired private CodaImportazioniService coda;
    @Autowired private ConfermaMassivaImportazioniService massiva;
    @Autowired private ImportazioneDocumentaleRepository repository;
    @Autowired private DocumentoAmministrativoRepository documenti;
    @Autowired private RegistrazioneIvaRepository registrazioniIva;

    @MockBean private StorageDocumentiService storage;
    @MockBean private ImportazioneAutomaticaService automazione;
    @MockBean private AmministrazioneService amministrazione;

    @AfterEach
    void pulisceImportazioniQuandoIlTestNonHaUnaTransazioneEsterna() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            repository.deleteAllInBatch();
        }
    }

    @BeforeEach
    void configuraStorageSintetico() throws Exception {
        when(storage.salva(any())).thenAnswer(invocation ->
            "h2-test/" + repository.count() + "/" + invocation.getArgument(0, org.springframework.web.multipart.MultipartFile.class).getOriginalFilename());
        doNothing().when(storage).elimina(any());
    }


    @Test
    void retryRecuperaDocumentoGiaCommitatoSenzaRicrearlo() throws Exception {
        ImportazioneDocumentale codaItem = new ImportazioneDocumentale();
        codaItem.setNomeOriginale("fattura-retry.xml");
        codaItem.setTipoContenuto("application/xml");
        codaItem.setDimensioneBytes(100);
        codaItem.setSha256("sha-retry-unique");
        codaItem.setPercorsoStorage("h2-test/originale-retry.xml");
        codaItem.setStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
        codaItem.setAnteprimaJson("{}");
        codaItem = repository.saveAndFlush(codaItem);

        DocumentoAmministrativo giaCreato = new DocumentoAmministrativo();
        giaCreato.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        giaCreato.setStato(DocumentoAmministrativo.Stato.BOZZA);
        giaCreato.setDataDocumento(java.time.LocalDate.of(2026, 12, 20));
        giaCreato.setImponibile(new java.math.BigDecimal("100.00"));
        giaCreato.setImposta(new java.math.BigDecimal("22.00"));
        giaCreato.setTotale(new java.math.BigDecimal("122.00"));
        giaCreato.setDatiEstratti("{\"importazioneCodaId\":" + codaItem.getId()
            + ",\"importazioneCodaSha256\":\"sha-retry-unique\"}");
        giaCreato = documenti.saveAndFlush(giaCreato);
        Long documentoId = giaCreato.getId();

        DocumentoRequest richiestaDocumento = new DocumentoRequest(
            DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO, DocumentoAmministrativo.Stato.BOZZA,
            "R-1", java.time.LocalDate.of(2026, 12, 20), null, null,
            new java.math.BigDecimal("100.00"), new java.math.BigDecimal("22.00"),
            new java.math.BigDecimal("122.00"), "EUR", "Retry sintetico");

        DocumentoAmministrativo recuperato = coda.conferma(codaItem.getId(),
            new ImportazioneConfermaRequest(richiestaDocumento, null));

        assertEquals(documentoId, recuperato.getId());
        ImportazioneDocumentale aggiornato = repository.findById(codaItem.getId()).orElseThrow();
        assertEquals(ImportazioneDocumentale.Stato.REGISTRATA, aggiornato.getStato());
        assertEquals(documentoId, aggiornato.getDocumentoId());
        assertNull(aggiornato.getPercorsoStorage());
        verifyNoInteractions(automazione);
        verify(storage, never()).leggi(anyString());
        verify(storage).elimina("h2-test/originale-retry.xml");
        assertEquals(1, documenti.count());
    }

    @Test
    void acquisisceDueFattureXmlDaZipConParsingRealeEPersistenzaH2() throws Exception {
        MockMultipartFile zip = zip(
            "fatture/acquisto.xml", fattura("FORNITORE TEST", "01234567890", "M&C AUTO SNC", "02774460204", "A-1"),
            "fatture/vendita.xml", fattura("M&C AUTO SNC", "02774460204", "CLIENTE TEST", "09876543210", "V-1")
        );

        var risultati = coda.acquisisciZip(zip);

        assertEquals(2, risultati.size());
        assertEquals(2, repository.count());
        assertTrue(risultati.stream().allMatch(r -> "DA_REVISIONARE".equals(r.stato())));
        assertEquals(List.of("ACQUISTO", "VENDITA"), risultati.stream()
            .map(r -> r.preview().campiDocumento().get("direzioneSuggerita").toString()).sorted().toList());
        assertTrue(risultati.stream().allMatch(r -> r.sha256() != null && r.preview() != null));
    }

    @Test
    void zipAgenziaEntrateIgnoraMetadatiEstraeP7mEDeduplicaXmlEquivalente() throws Exception {
        String xml = fattura("FORNITORE TEST", "01234567890", "M&C AUTO SNC", "02774460204", "AE-1");
        byte[] xmlBytes = xml.getBytes(StandardCharsets.UTF_8);
        CMSSignedDataGenerator generator = new CMSSignedDataGenerator();
        byte[] p7m = generator.generate(new CMSProcessableByteArray(xmlBytes), true).getEncoded();

        MockMultipartFile archivio = zipBytes(Map.of(
            "IT01234567890_00001.xml", xmlBytes,
            "IT01234567890_00001_metaDato.xml", "<metadati/>".getBytes(StandardCharsets.UTF_8),
            "IT01234567890_00001.xml.p7m_metaDato.xml", "<metadati-firma/>".getBytes(StandardCharsets.UTF_8),
            "IT01234567890_00001.xml.p7m", p7m
        ));

        var risultati = coda.acquisisciZip(archivio);

        // I due file di metadati non entrano negli esiti e non generano righe ERRORE.
        assertEquals(2, risultati.size());
        assertTrue(risultati.stream().allMatch(r -> "DA_REVISIONARE".equals(r.stato())));
        assertTrue(risultati.stream().allMatch(r -> r.preview() != null));
        // XML semplice e XML estratto dal P7M hanno lo stesso hash: un solo elemento persistito/upload.
        assertEquals(1, repository.count());
        verify(storage, times(1)).salva(any());
        assertEquals(risultati.get(0).sha256(), risultati.get(1).sha256());
    }

    @Test
    void zipAgenziaEntrateConCentoVociImportaSoloLeCinquantaFattureEDeduplicaRetry() throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        CMSSignedDataGenerator generator = new CMSSignedDataGenerator();

        // Struttura aggregata riferita al caso reale: 31 XML + 19 P7M + 50 metadati.
        for (int i = 1; i <= 31; i++) {
            String nome = "IT01234567890_" + String.format("%05d", i) + ".xml";
            byte[] xml = fattura("FORNITORE TEST", "01234567890", "M&C AUTO SNC",
                "02774460204", "XML-" + i).getBytes(StandardCharsets.UTF_8);
            entries.put(nome, xml);
            entries.put(nome.substring(0, nome.length() - 4) + "_metaDato.xml",
                "<metadati/>".getBytes(StandardCharsets.UTF_8));
        }
        for (int i = 32; i <= 50; i++) {
            String nome = "IT01234567890_" + String.format("%05d", i) + ".xml.p7m";
            byte[] xml = fattura("FORNITORE TEST", "01234567890", "M&C AUTO SNC",
                "02774460204", "P7M-" + i).getBytes(StandardCharsets.UTF_8);
            byte[] p7m = generator.generate(new CMSProcessableByteArray(xml), true).getEncoded();
            entries.put(nome, p7m);
            entries.put(nome + "_metaDato.xml", "<metadati-firma/>".getBytes(StandardCharsets.UTF_8));
        }

        assertEquals(100, entries.size());
        assertEquals(31, entries.keySet().stream().filter(n -> n.endsWith(".xml")
            && !n.endsWith("_metaDato.xml") && !n.endsWith(".xml.p7m_metaDato.xml")).count());
        assertEquals(19, entries.keySet().stream().filter(n -> n.endsWith(".xml.p7m")).count());
        assertEquals(31, entries.keySet().stream()
            .filter(n -> n.endsWith("_metaDato.xml") && !n.endsWith(".xml.p7m_metaDato.xml")).count());
        assertEquals(19, entries.keySet().stream()
            .filter(n -> n.endsWith(".xml.p7m_metaDato.xml")).count());

        MockMultipartFile archivio = zipBytes(entries);
        var prima = coda.acquisisciZip(archivio);

        assertEquals(50, prima.size(), "Solo le 50 fatture devono produrre esiti");
        assertTrue(prima.stream().allMatch(r -> "DA_REVISIONARE".equals(r.stato())),
            "Nessun metadato deve generare una riga ERRORE");
        assertTrue(prima.stream().allMatch(r -> r.preview() != null && r.sha256() != null));
        assertEquals(50, prima.stream().map(r -> r.sha256()).distinct().count(),
            "Le 50 fatture sintetiche hanno contenuti distinti");
        assertEquals(50, repository.count());
        verify(storage, times(50)).salva(any());

        // Retry dello stesso archivio: restituisce gli stessi documenti, senza nuovi upload o record.
        var retry = coda.acquisisciZip(archivio);
        assertEquals(50, retry.size());
        assertEquals(50, repository.count());
        assertEquals(prima.stream().map(r -> r.sha256()).sorted().toList(),
            retry.stream().map(r -> r.sha256()).sorted().toList());
        verify(storage, times(50)).salva(any());
    }


    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void confermaMassivaH2SuCinquantaDocumentiConBatchDaCinqueERetryDopoInterruzioneA20() throws Exception {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        CMSSignedDataGenerator generator = new CMSSignedDataGenerator();
        for (int i = 1; i <= 31; i++) {
            String nome = "IT01234567890_" + String.format("%05d", i) + ".xml";
            entries.put(nome, fattura("FORNITORE TEST", "01234567890", "M&C AUTO SNC",
                "02774460204", "M-" + i).getBytes(StandardCharsets.UTF_8));
            entries.put(nome.substring(0, nome.length() - 4) + "_metaDato.xml", "<m/>".getBytes(StandardCharsets.UTF_8));
        }
        for (int i = 32; i <= 50; i++) {
            String nome = "IT01234567890_" + String.format("%05d", i) + ".xml.p7m";
            byte[] xml = fattura("FORNITORE TEST", "01234567890", "M&C AUTO SNC",
                "02774460204", "M-" + i).getBytes(StandardCharsets.UTF_8);
            entries.put(nome, generator.generate(new CMSProcessableByteArray(xml), true).getEncoded());
            entries.put(nome + "_metaDato.xml", "<m/>".getBytes(StandardCharsets.UTF_8));
        }
        var acquisiti = coda.acquisisciZip(zipBytes(entries));
        assertEquals(50, acquisiti.size());
        assertEquals(50, repository.count());

        when(storage.leggi(anyString())).thenReturn("<fattura sintetica/>".getBytes(StandardCharsets.UTF_8));
        java.util.concurrent.atomic.AtomicLong documentoIds = new java.util.concurrent.atomic.AtomicLong(1000);
        when(automazione.conferma(any(org.springframework.web.multipart.MultipartFile.class), any(ImportazioneConfermaRequest.class)))
            .thenAnswer(invocation -> {
                assertTrue(TransactionSynchronizationManager.isActualTransactionActive(),
                    "Ogni documento deve essere confermato in una transazione isolata");
                DocumentoAmministrativo documento = new DocumentoAmministrativo();
                documento.setId(documentoIds.incrementAndGet());
                return documento;
            });

        List<ImportazioneConfermaMassivaItemRequest> richieste = new java.util.ArrayList<>();
        for (var item : acquisiti) {
            var preview = item.preview();
            var fields = preview.campiDocumento();
            var data = java.time.LocalDate.parse(fields.get("data").toString());
            var tipo = DocumentoAmministrativo.Tipo.valueOf(preview.tipoSuggerito());
            var documento = new DocumentoRequest(tipo, DocumentoAmministrativo.Stato.BOZZA,
                fields.get("numero").toString(), data, null, null, new java.math.BigDecimal("100.00"),
                new java.math.BigDecimal("22.00"), new java.math.BigDecimal("122.00"), "EUR", "Test H2");
            richieste.add(new ImportazioneConfermaMassivaItemRequest(item.id(),
                new ImportazioneConfermaRequest(documento, null)));
        }

        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        // Simula un arresto improvviso dopo quattro richieste da cinque (20/50 commit).
        for (int offset = 0; offset < 20; offset += 5) {
            var parziale = massiva.conferma(new ImportazioneConfermaMassivaRequest(
                richieste.subList(offset, offset + 5)));
            assertEquals(5, parziale.richiesti());
            assertEquals(5, parziale.registrati());
            assertEquals(0, parziale.errori());
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        }
        assertEquals(20, repository.findAll().stream()
            .filter(x -> x.getStato() == ImportazioneDocumentale.Stato.REGISTRATA).count());
        assertEquals(30, repository.findAll().stream()
            .filter(x -> x.getStato() == ImportazioneDocumentale.Stato.DA_REVISIONARE).count());

        // Ripartenza: si ritrasmettono tutti gli ID. I primi 20 sono riconosciuti come già registrati.
        int giaRegistrati = 0;
        int registrati = 0;
        for (int offset = 0; offset < 50; offset += 5) {
            var parziale = massiva.conferma(new ImportazioneConfermaMassivaRequest(
                richieste.subList(offset, offset + 5)));
            assertEquals(5, parziale.richiesti());
            giaRegistrati += parziale.giaRegistrati();
            registrati += parziale.registrati();
            assertEquals(0, parziale.errori());
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        }

        assertEquals(20, giaRegistrati);
        assertEquals(30, registrati);
        assertEquals(50, repository.count());
        assertEquals(50, repository.findAll().stream()
            .filter(x -> x.getStato() == ImportazioneDocumentale.Stato.REGISTRATA).count());
        verify(automazione, times(50)).conferma(any(org.springframework.web.multipart.MultipartFile.class), any(ImportazioneConfermaRequest.class));
        verify(storage, times(50)).leggi(anyString());
    }

    @Test
    void treZipT1T2T3Producono155ElementiUniciSoloInCodaSenzaDocumentiNeIva() throws Exception {
        Map<String, byte[]> t1 = new LinkedHashMap<>();
        Map<String, byte[]> t2 = new LinkedHashMap<>();
        Map<String, byte[]> t3 = new LinkedHashMap<>();
        Map<String, byte[]> originali = new LinkedHashMap<>();

        for (int i = 1; i <= 52; i++) {
            String xmlTesto = fattura("FORNITORE DEMO SRL", "11111111115", "AZIENDA DEMO SRL",
                "22222222220", "T1-" + i);
            if (i <= 2) xmlTesto = xmlTesto.replace("<Data>2026-12-20</Data>", "<Data>2026-04-01</Data>");
            byte[] xml = xmlTesto.getBytes(StandardCharsets.UTF_8);
            originali.put("T1-" + i, xml);
            t1.put("T1/fattura-" + i + ".xml", xml);
        }
        for (int i = 1; i <= 51; i++) {
            byte[] xml = fattura("FORNITORE DEMO SRL", "11111111115", "AZIENDA DEMO SRL",
                "22222222220", "T2-" + i).getBytes(StandardCharsets.UTF_8);
            t2.put("T2/fattura-" + i + ".xml", xml);
        }
        t2.put("T2/duplicato-1-aprile.xml", originali.get("T1-1"));
        for (int i = 1; i <= 52; i++) {
            byte[] xml = fattura("FORNITORE DEMO SRL", "11111111115", "AZIENDA DEMO SRL",
                "22222222220", "T3-" + i).getBytes(StandardCharsets.UTF_8);
            t3.put("T3/fattura-" + i + ".xml", xml);
        }
        t3.put("T3/duplicato-2-aprile.xml", originali.get("T1-2"));

        var esitiT1 = coda.acquisisciZip(zipBytes(t1));
        var esitiT2 = coda.acquisisciZip(zipBytes(t2));
        var esitiT3 = coda.acquisisciZip(zipBytes(t3));

        assertEquals(52, esitiT1.size());
        assertEquals(52, esitiT2.size());
        assertEquals(53, esitiT3.size());
        assertEquals(155, repository.count(), "Due duplicati SHA-256 tra gli archivi devono riusare la coda esistente");
        assertEquals(155, repository.countByStato(ImportazioneDocumentale.Stato.DA_REVISIONARE));
        assertEquals(0, documenti.count(), "L'acquisizione ZIP non deve creare documenti amministrativi");
        assertEquals(0, registrazioniIva.count(), "L'acquisizione ZIP non deve creare registrazioni IVA");
        assertTrue(java.util.stream.Stream.of(esitiT1, esitiT2, esitiT3).flatMap(List::stream)
            .allMatch(x -> "DA_REVISIONARE".equals(x.stato()) && x.preview() != null && x.sha256() != null));
        verify(storage, times(155)).salva(any());
        verifyNoInteractions(automazione);
    }

    @Test
    void riacquisizioneDelloStessoZipNonDuplicaLeImportazioni() throws Exception {
        MockMultipartFile zip = zip(
            "acquisto.xml", fattura("FORNITORE TEST", "01234567890", "M&C AUTO SNC", "02774460204", "A-2"),
            "vendita.xml", fattura("M&C AUTO SNC", "02774460204", "CLIENTE TEST", "09876543210", "V-2")
        );

        var prima = coda.acquisisciZip(zip);
        var seconda = coda.acquisisciZip(zip);

        assertEquals(2, prima.size());
        assertEquals(2, seconda.size());
        assertEquals(2, repository.count());
        assertEquals(prima.stream().map(r -> r.sha256()).sorted().toList(),
            seconda.stream().map(r -> r.sha256()).sorted().toList());
        verify(storage, times(2)).salva(any());
    }

    @Test
    void direzioneNonRiconosciutaRimaneDaVerificareNellaPreviewPersistita() throws Exception {
        MockMultipartFile xml = new MockMultipartFile("file", "ambigua.xml", "application/xml",
            fattura("SOGGETTO A", "01111111111", "SOGGETTO B", "02222222222", "AMB-1")
                .getBytes(StandardCharsets.UTF_8));

        var acquisita = coda.acquisisci(xml);

        assertEquals("DA_REVISIONARE", acquisita.stato());
        assertEquals("DA_VERIFICARE", acquisita.preview().campiDocumento().get("direzioneSuggerita"));
        assertEquals(1, repository.count());
    }


    @Test
    void pdfTestualeVieneEstrattoConAvvisiDiRevisioneEPersistenzaH2() throws Exception {
        byte[] pdf;
        try (PDDocument documento = new PDDocument()) {
            PDPage pagina = new PDPage();
            documento.addPage(pagina);
            try (PDPageContentStream stream = new PDPageContentStream(documento, pagina)) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                stream.newLineAtOffset(50, 750);
                stream.showText("Atto di compravendita veicolo - documento di prova sintetico");
                stream.newLineAtOffset(0, -20);
                stream.showText("Data: 20/12/2026");
                stream.newLineAtOffset(0, -20);
                stream.showText("Prezzo di vendita: 12500,00 EUR");
                stream.newLineAtOffset(0, -20);
                stream.showText("Pagamento: bonifico bancario - dati da verificare manualmente");
                stream.endText();
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            documento.save(output);
            pdf = output.toByteArray();
        }

        MockMultipartFile file = new MockMultipartFile("file", "atto-test.pdf", "application/pdf", pdf);
        var acquisita = coda.acquisisci(file);

        assertEquals("DA_REVISIONARE", acquisita.stato());
        assertEquals("PDF_TEXT", acquisita.preview().metodoEstrazione());
        assertEquals("2026-12-20", acquisita.preview().campiDocumento().get("data"));
        assertEquals("12500,00", acquisita.preview().campiDocumento().get("prezzo"));
        assertTrue(acquisita.preview().avvisi().stream()
            .anyMatch(avviso -> avviso.contains("devono essere verificati")));
        assertEquals(1, repository.count());
    }

    private MockMultipartFile zip(String... pathAndXml) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream output = new ZipOutputStream(bytes)) {
            for (int i = 0; i < pathAndXml.length; i += 2) {
                output.putNextEntry(new ZipEntry(pathAndXml[i]));
                output.write(pathAndXml[i + 1].getBytes(StandardCharsets.UTF_8));
                output.closeEntry();
            }
        }
        return new MockMultipartFile("file", "test.zip", "application/zip", bytes.toByteArray());
    }

    private MockMultipartFile zipBytes(Map<String, byte[]> entries) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream output = new ZipOutputStream(bytes)) {
            for (var entry : entries.entrySet()) {
                output.putNextEntry(new ZipEntry(entry.getKey()));
                output.write(entry.getValue());
                output.closeEntry();
            }
        }
        return new MockMultipartFile("file", "agenzia-entrate-test.zip",
            "application/zip", bytes.toByteArray());
    }

    private String fattura(String cedente, String pivaCedente, String cessionario,
                           String pivaCessionario, String numero) {
        return """
            <?xml version="1.0" encoding="UTF-8"?>
            <FatturaElettronica versione="FPR12" xmlns="http://ivaservizi.agenziaentrate.gov.it/docs/xsd/fatture/v1.2">
              <FatturaElettronicaHeader>
                <CedentePrestatore><DatiAnagrafici><IdFiscaleIVA><IdPaese>IT</IdPaese><IdCodice>%s</IdCodice></IdFiscaleIVA><Anagrafica><Denominazione>%s</Denominazione></Anagrafica></DatiAnagrafici></CedentePrestatore>
                <CessionarioCommittente><DatiAnagrafici><IdFiscaleIVA><IdPaese>IT</IdPaese><IdCodice>%s</IdCodice></IdFiscaleIVA><Anagrafica><Denominazione>%s</Denominazione></Anagrafica></DatiAnagrafici></CessionarioCommittente>
              </FatturaElettronicaHeader>
              <FatturaElettronicaBody>
                <DatiGenerali><DatiGeneraliDocumento><TipoDocumento>TD01</TipoDocumento><Divisa>EUR</Divisa><Data>2026-12-20</Data><Numero>%s</Numero><ImportoTotaleDocumento>122.00</ImportoTotaleDocumento></DatiGeneraliDocumento></DatiGenerali>
                <DatiBeniServizi><DettaglioLinee><NumeroLinea>1</NumeroLinea><Descrizione>Servizio di prova</Descrizione><PrezzoTotale>100.00</PrezzoTotale><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee><DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA><ImponibileImporto>100.00</ImponibileImporto><Imposta>22.00</Imposta></DatiRiepilogo></DatiBeniServizi>
              </FatturaElettronicaBody>
            </FatturaElettronica>
            """.formatted(pivaCedente, cedente.replace("&", "&amp;"), pivaCessionario, cessionario.replace("&", "&amp;"), numero);
    }

    @TestConfiguration
    static class Config {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
    }
}
