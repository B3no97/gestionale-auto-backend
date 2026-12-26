package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.repository.ImportazioneDocumentaleRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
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
@Import({CodaImportazioniService.class, ImportazioneDocumentoService.class,
    ImportazioneZipService.class, ImportazioneH2IntegrationTest.Config.class})
class ImportazioneH2IntegrationTest {
    @Autowired private CodaImportazioniService coda;
    @Autowired private ImportazioneDocumentaleRepository repository;

    @MockBean private StorageDocumentiService storage;
    @MockBean private ImportazioneAutomaticaService automazione;
    @MockBean private AmministrazioneService amministrazione;

    @BeforeEach
    void configuraStorageSintetico() throws Exception {
        when(storage.salva(any())).thenAnswer(invocation ->
            "h2-test/" + repository.count() + "/" + invocation.getArgument(0, org.springframework.web.multipart.MultipartFile.class).getOriginalFilename());
        doNothing().when(storage).elimina(any());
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

    private String fattura(String cedente, String pivaCedente, String cessionario,
                           String pivaCessionario, String numero) {
        return """
            <?xml version="1.0" encoding="UTF-8"?>
            <FatturaElettronica versione="FPR12">
              <FatturaElettronicaHeader>
                <CedentePrestatore><DatiAnagrafici><IdFiscaleIVA><IdPaese>IT</IdPaese><IdCodice>%s</IdCodice></IdFiscaleIVA><Anagrafica><Denominazione>%s</Denominazione></Anagrafica></DatiAnagrafici></CedentePrestatore>
                <CessionarioCommittente><DatiAnagrafici><IdFiscaleIVA><IdPaese>IT</IdPaese><IdCodice>%s</IdCodice></IdFiscaleIVA><Anagrafica><Denominazione>%s</Denominazione></Anagrafica></DatiAnagrafici></CessionarioCommittente>
              </FatturaElettronicaHeader>
              <FatturaElettronicaBody>
                <DatiGenerali><DatiGeneraliDocumento><TipoDocumento>TD01</TipoDocumento><Divisa>EUR</Divisa><Data>2026-12-20</Data><Numero>%s</Numero><ImportoTotaleDocumento>122.00</ImportoTotaleDocumento></DatiGeneraliDocumento></DatiGenerali>
                <DatiBeniServizi><DettaglioLinee><NumeroLinea>1</NumeroLinea><Descrizione>Servizio di prova</Descrizione><PrezzoTotale>100.00</PrezzoTotale><AliquotaIVA>22.00</AliquotaIVA></DettaglioLinee><DatiRiepilogo><AliquotaIVA>22.00</AliquotaIVA><ImponibileImporto>100.00</ImponibileImporto><Imposta>22.00</Imposta></DatiRiepilogo></DatiBeniServizi>
              </FatturaElettronicaBody>
            </FatturaElettronica>
            """.formatted(pivaCedente, cedente, pivaCessionario, cessionario, numero);
    }

    @TestConfiguration
    static class Config {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
    }
}
