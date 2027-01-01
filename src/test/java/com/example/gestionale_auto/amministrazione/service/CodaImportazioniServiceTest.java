package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ImportazionePreview;
import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneConfermaRequest;
import org.mockito.ArgumentCaptor;
import org.springframework.web.multipart.MultipartFile;
import com.example.gestionale_auto.amministrazione.repository.ImportazioneDocumentaleRepository;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.transaction.annotation.Transactional;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class CodaImportazioniServiceTest {

    @Test
    void acquisizioneArchiviaOriginaleEAnteprimaInCodaPersistente() throws Exception {
        ImportazioneDocumentoService parser = mock(ImportazioneDocumentoService.class);
        ImportazioneZipService zip = mock(ImportazioneZipService.class);
        ImportazioneAutomaticaService automazione = mock(ImportazioneAutomaticaService.class);
        ImportazioneDocumentaleRepository repository = mock(ImportazioneDocumentaleRepository.class);
        StorageDocumentiService storage = mock(StorageDocumentiService.class);
        DocumentoAmministrativoRepository documenti = mock(DocumentoAmministrativoRepository.class);
        ObjectMapper mapper = new ObjectMapper();
        ImportazionePreview preview = new ImportazionePreview(
            "XML_FATTURAPA", "PARSING_XML", "FATTURA_ACQUISTO",
            Map.of(), Map.of(), Map.of(), List.of(), List.of(), List.of(), Map.of(), null, List.of()
        );
        MockMultipartFile file = new MockMultipartFile(
            "file", "fattura.xml", "application/xml", "<FatturaElettronica/>".getBytes()
        );
        when(parser.analizza(file)).thenReturn(preview);
        when(repository.findFirstBySha256OrderByCreatoIlDesc(anyString())).thenReturn(Optional.empty());
        when(storage.salva(file)).thenReturn("amministrazione/00000000-0000-0000-0000-000000000001/fattura.xml");
        when(repository.save(any(ImportazioneDocumentale.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CodaImportazioniService service = new CodaImportazioniService(
            parser, zip, automazione, repository, documenti, storage, mapper
        );

        var result = service.acquisisci(file);

        assertEquals("DA_REVISIONARE", result.stato());
        assertEquals("fattura.xml", result.nomeOriginale());
        assertEquals(preview.formato(), result.preview().formato());
        assertNotNull(result.sha256());
        verify(storage).salva(file);
        verify(repository).save(any(ImportazioneDocumentale.class));
    }

    @Test
    void acquisizioneZipProcessa50Documenti50MetadatiEIlRetryDeduplicaSenzaNuoviUpload() throws Exception {
        ImportazioneDocumentoService parser = mock(ImportazioneDocumentoService.class);
        ImportazionePreview preview = new ImportazionePreview(
            "XML_FATTURAPA", "PARSING_XML", "FATTURA_ACQUISTO",
            Map.of(), Map.of(), Map.of(), List.of(), List.of(), List.of(), Map.of(), null, List.of()
        );
        when(parser.analizza(any())).thenReturn(preview);
        ImportazioneZipService zip = new ImportazioneZipService(parser);
        ImportazioneDocumentaleRepository repository = mock(ImportazioneDocumentaleRepository.class);
        StorageDocumentiService storage = mock(StorageDocumentiService.class);
        DocumentoAmministrativoRepository documenti = mock(DocumentoAmministrativoRepository.class);
        Map<String, ImportazioneDocumentale> archiviate = new HashMap<>();
        when(repository.findAllBySha256(anyString()))
            .thenAnswer(invocation -> {
                ImportazioneDocumentale existing = archiviate.get(invocation.getArgument(0));
                return existing == null ? List.of() : List.of(existing);
            });
        when(repository.save(any(ImportazioneDocumentale.class))).thenAnswer(invocation -> {
            ImportazioneDocumentale entity = invocation.getArgument(0);
            archiviate.put(entity.getSha256(), entity);
            return entity;
        });
        when(storage.salva(any())).thenReturn("r2:amministrazione/test/fattura.xml");

        CodaImportazioniService service = new CodaImportazioniService(
            parser, zip, mock(ImportazioneAutomaticaService.class), repository, documenti, storage, new ObjectMapper()
        );
        MockMultipartFile archivio = zipCinquantaDocumentiECinquantaMetadati();

        var prima = service.acquisisciZip(archivio);
        assertEquals(50, prima.size());
        assertEquals(50, archiviate.size());
        verify(storage, times(50)).salva(any());

        var retry = service.acquisisciZip(archivio);
        assertEquals(50, retry.size());
        assertEquals(50, archiviate.size());
        verify(storage, times(50)).salva(any());
        verify(repository, times(50)).save(any(ImportazioneDocumentale.class));
        verify(parser, times(100)).analizza(any());

        assertNull(CodaImportazioniService.class.getMethod("acquisisciZip", org.springframework.web.multipart.MultipartFile.class)
            .getAnnotation(Transactional.class), "Il batch ZIP non deve aprire una transazione unica");
    }

    private MockMultipartFile zipCinquantaDocumentiECinquantaMetadati() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (int i = 0; i < 31; i++) {
                zip.putNextEntry(new ZipEntry("Fatture/fattura-" + i + ".xml"));
                zip.write(("<FatturaElettronica><Numero>XML-" + i + "</Numero></FatturaElettronica>").getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            for (int i = 0; i < 19; i++) {
                byte[] xml = ("<FatturaElettronica><Numero>P7M-" + i + "</Numero></FatturaElettronica>").getBytes(StandardCharsets.UTF_8);
                byte[] cms = new CMSSignedDataGenerator().generate(new CMSProcessableByteArray(xml), true).getEncoded();
                zip.putNextEntry(new ZipEntry("Fatture/firmata-" + i + ".xml.p7m"));
                zip.write(cms);
                zip.closeEntry();
            }
            for (int i = 0; i < 50; i++) {
                zip.putNextEntry(new ZipEntry("Fatture/fattura-" + i + "_metadato.xml"));
                zip.write("<Metadati/>".getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return new MockMultipartFile("file", "fatture-sintetiche.zip", "application/zip", bytes.toByteArray());
    }

    @Test
    void laCodaRestituisceAnteprimaCompattaMaMantieneIlJsonCompletoPersistito() {
        ImportazioneDocumentaleRepository repository = mock(ImportazioneDocumentaleRepository.class);
        ImportazioneDocumentale elemento = new ImportazioneDocumentale();
        elemento.setStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
        elemento.setNomeOriginale("fattura.xml");
        elemento.setAnteprimaJson("""
            {"formato":"XML_FATTURAPA","metodoEstrazione":"PARSING_XML","tipoSuggerito":"FATTURA_ACQUISTO",
             "campiDocumento":{"numero":"1","xmlCompleto":{"FatturaElettronica":{"Numero":"1"}}},
             "cedentePrestatore":{},"cessionarioCommittente":{},"righe":[],"riepiloghiIva":[],
             "pagamenti":[],"veicolo":{},"avvisi":[]}
            """);
        when(repository.findTop100ByStatoInOrderByCreatoIlDesc(List.of(
            ImportazioneDocumentale.Stato.DA_REVISIONARE,
            ImportazioneDocumentale.Stato.ERRORE
        ))).thenReturn(List.of(elemento));
        CodaImportazioniService service = new CodaImportazioniService(
            mock(ImportazioneDocumentoService.class), mock(ImportazioneZipService.class),
            mock(ImportazioneAutomaticaService.class), repository, mock(DocumentoAmministrativoRepository.class),
            mock(StorageDocumentiService.class), new ObjectMapper()
        );

        var result = service.coda();

        assertEquals(1, result.size());
        assertNotNull(result.get(0).preview());
        assertEquals("1", result.get(0).preview().campiDocumento().get("numero"));
        assertFalse(result.get(0).preview().campiDocumento().containsKey("xmlCompleto"));
        assertTrue(elemento.getAnteprimaJson().contains("xmlCompleto"),
            "La versione completa deve restare persistita");
    }

    @Test
    void confermaRipristinaXmlCompletoDallaCodaEConservaIFlagClient() throws Exception {
        ImportazioneDocumentaleRepository repository = mock(ImportazioneDocumentaleRepository.class);
        DocumentoAmministrativoRepository documenti = mock(DocumentoAmministrativoRepository.class);
        StorageDocumentiService storage = mock(StorageDocumentiService.class);
        ImportazioneAutomaticaService automazione = mock(ImportazioneAutomaticaService.class);
        ImportazioneDocumentale elemento = new ImportazioneDocumentale();
        elemento.setStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
        elemento.setNomeOriginale("fattura.xml");
        elemento.setTipoContenuto("application/xml");
        elemento.setPercorsoStorage("r2:amministrazione/test/fattura.xml");
        elemento.setAnteprimaJson("""
            {"formato":"XML_FATTURAPA","metodoEstrazione":"PARSING_XML","tipoSuggerito":"FATTURA_ACQUISTO",
             "campiDocumento":{"numero":"1","xmlCompleto":{"FatturaElettronica":{"Numero":"1"}}},
             "cedentePrestatore":{},"cessionarioCommittente":{},"righe":[],"riepiloghiIva":[],
             "pagamenti":[],"veicolo":{},"avvisi":[]}
            """);
        DocumentoAmministrativo documento = mock(DocumentoAmministrativo.class);
        when(documento.getId()).thenReturn(42L);
        when(repository.findByIdForUpdate(7L)).thenReturn(Optional.of(elemento));
        when(repository.save(any(ImportazioneDocumentale.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(storage.leggi(elemento.getPercorsoStorage())).thenReturn("<FatturaElettronica/>".getBytes());
        when(automazione.conferma(any(MultipartFile.class), any(ImportazioneConfermaRequest.class))).thenReturn(documento);

        CodaImportazioniService service = new CodaImportazioniService(
            mock(ImportazioneDocumentoService.class), mock(ImportazioneZipService.class),
            automazione, repository, mock(DocumentoAmministrativoRepository.class), storage, new ObjectMapper()
        );
        ImportazioneConfermaRequest request = new ImportazioneConfermaRequest(null, """
            {"formato":"XML_FATTURAPA","campiDocumento":{"numero":"1"},
             "direzioneConfermata":"ACQUISTO","verificatoDallUtenteIl":"2026-12-26T14:00:00Z"}
            """);

        service.conferma(7L, request);

        ArgumentCaptor<ImportazioneConfermaRequest> captor = ArgumentCaptor.forClass(ImportazioneConfermaRequest.class);
        verify(automazione).conferma(any(MultipartFile.class), captor.capture());
        var dati = new ObjectMapper().readTree(captor.getValue().datiEstratti());
        assertTrue(dati.path("campiDocumento").has("xmlCompleto"));
        assertEquals("ACQUISTO", dati.path("direzioneConfermata").asText());
        assertEquals("2026-12-26T14:00:00Z", dati.path("verificatoDallUtenteIl").asText());
        assertEquals(ImportazioneDocumentale.Stato.REGISTRATA, elemento.getStato());
        verify(storage).elimina("r2:amministrazione/test/fattura.xml");
    }

    @Test
    void confermaUnificataUsaAcquisizioneNellaTransazioneChiamanteSenzaAutomazioneSeparata() throws Exception {
        ImportazioneDocumentoService parser = mock(ImportazioneDocumentoService.class);
        ImportazioneDocumentaleRepository repository = mock(ImportazioneDocumentaleRepository.class);
        DocumentoAmministrativoRepository documenti = mock(DocumentoAmministrativoRepository.class);
        StorageDocumentiService storage = mock(StorageDocumentiService.class);
        ImportazioneAutomaticaService automazione = mock(ImportazioneAutomaticaService.class);
        ImportazioneDocumentale elemento = new ImportazioneDocumentale();
        elemento.setId(7L);
        elemento.setStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
        elemento.setNomeOriginale("fattura.xml");
        elemento.setTipoContenuto("application/xml");
        elemento.setPercorsoStorage("r2:fattura.xml");
        elemento.setSha256("abc123");
        elemento.setAnteprimaJson("""
            {"bozzaFattura":{"versione":3,"direzione":"ACQUISTO","documento":{
              "tipo":"FATTURA_ACQUISTO","numeroDocumento":"PROVA-1","dataDocumento":"2027-01-01",
              "imponibile":100.00,"imposta":22.00,"totale":122.00,"valuta":"EUR"}}}
            """);
        DocumentoAmministrativo documento = mock(DocumentoAmministrativo.class);
        when(documento.getId()).thenReturn(41L);
        when(repository.findByIdForUpdate(7L)).thenReturn(Optional.of(elemento));
        when(documenti.findFirstByDatiEstrattiContaining(anyString())).thenReturn(Optional.empty());
        when(repository.save(any(ImportazioneDocumentale.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(storage.leggi("r2:fattura.xml")).thenReturn("<FatturaElettronica/>".getBytes(StandardCharsets.UTF_8));
        when(parser.conferma(any(MultipartFile.class), any(ImportazioneConfermaRequest.class))).thenReturn(documento);

        CodaImportazioniService service = new CodaImportazioniService(
            parser, mock(ImportazioneZipService.class), automazione, repository,
            documenti, storage, new ObjectMapper().findAndRegisterModules());

        DocumentoAmministrativo result = service.confermaBozzaFatturaUnificata(7L, 3L);

        assertSame(documento, result);
        assertEquals(ImportazioneDocumentale.Stato.REGISTRATA, elemento.getStato());
        assertEquals(41L, elemento.getDocumentoId());
        ArgumentCaptor<ImportazioneConfermaRequest> richiesta = ArgumentCaptor.forClass(ImportazioneConfermaRequest.class);
        verify(parser).conferma(any(MultipartFile.class), richiesta.capture());
        var snapshotConfermato = new ObjectMapper().readTree(richiesta.getValue().datiEstratti());
        assertEquals(4, snapshotConfermato.path("rianalisiSnapshotVersione").asInt());
        assertTrue(snapshotConfermato.path("rianalisiSnapshotIl").isTextual());
        verify(automazione, never()).conferma(any(MultipartFile.class), any(ImportazioneConfermaRequest.class));
        verify(storage, never()).elimina("r2:fattura.xml");
    }

    @Test
    void confermaUnificataRiprendeDocumentoPreesistenteSenzaRicrearlo() throws Exception {
        ImportazioneDocumentaleRepository repository = mock(ImportazioneDocumentaleRepository.class);
        DocumentoAmministrativoRepository documenti = mock(DocumentoAmministrativoRepository.class);
        StorageDocumentiService storage = mock(StorageDocumentiService.class);
        ImportazioneDocumentoService parser = mock(ImportazioneDocumentoService.class);
        ImportazioneAutomaticaService automazione = mock(ImportazioneAutomaticaService.class);
        ImportazioneDocumentale elemento = new ImportazioneDocumentale();
        elemento.setId(7L);
        elemento.setStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
        elemento.setPercorsoStorage("r2:fattura.xml");
        DocumentoAmministrativo esistente = mock(DocumentoAmministrativo.class);
        when(esistente.getId()).thenReturn(41L);
        when(repository.findByIdForUpdate(7L)).thenReturn(Optional.of(elemento));
        when(documenti.findFirstByDatiEstrattiContaining("\"importazioneCodaId\":7,")).thenReturn(Optional.of(esistente));
        when(repository.save(any(ImportazioneDocumentale.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CodaImportazioniService service = new CodaImportazioniService(
            parser, mock(ImportazioneZipService.class), automazione, repository, documenti, storage, new ObjectMapper());

        DocumentoAmministrativo result = service.confermaBozzaFatturaUnificata(7L, 3L);

        assertSame(esistente, result);
        assertEquals(41L, elemento.getDocumentoId());
        assertEquals(ImportazioneDocumentale.Stato.REGISTRATA, elemento.getStato());
        verify(parser, never()).conferma(any(MultipartFile.class), any(ImportazioneConfermaRequest.class));
        verify(storage, never()).leggi(anyString());
    }

    @Test
    void ignoraSoloImportazioniAncoraInRevisione() {
        ImportazioneDocumentoService parser = mock(ImportazioneDocumentoService.class);
        ImportazioneZipService zip = mock(ImportazioneZipService.class);
        ImportazioneAutomaticaService automazione = mock(ImportazioneAutomaticaService.class);
        ImportazioneDocumentaleRepository repository = mock(ImportazioneDocumentaleRepository.class);
        StorageDocumentiService storage = mock(StorageDocumentiService.class);
        ImportazioneDocumentale elemento = new ImportazioneDocumentale();
        elemento.setStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
        when(repository.findByIdForUpdate(10L)).thenReturn(Optional.of(elemento));

        CodaImportazioniService service = new CodaImportazioniService(
            parser, zip, automazione, repository, mock(DocumentoAmministrativoRepository.class), storage, new ObjectMapper()
        );

        service.ignora(10L);

        assertEquals(ImportazioneDocumentale.Stato.IGNORATA, elemento.getStato());
        verify(repository).save(elemento);
    }

    @Test
    void ignoraImportazioneGiaIgnorataInModoIdempotente() {
        ImportazioneDocumentaleRepository repository = mock(ImportazioneDocumentaleRepository.class);
        ImportazioneDocumentale elemento = new ImportazioneDocumentale();
        elemento.setStato(ImportazioneDocumentale.Stato.IGNORATA);
        when(repository.findByIdForUpdate(12L)).thenReturn(Optional.of(elemento));
        CodaImportazioniService service = new CodaImportazioniService(
            mock(ImportazioneDocumentoService.class),
            mock(ImportazioneZipService.class),
            mock(ImportazioneAutomaticaService.class),
            repository,
            mock(DocumentoAmministrativoRepository.class),
            mock(StorageDocumentiService.class),
            new ObjectMapper()
        );

        assertDoesNotThrow(() -> service.ignora(12L));
        verify(repository, never()).save(any());
    }

    @Test
    void nonConsenteDiIgnorareUnaImportazioneGiaRegistrata() {
        ImportazioneDocumentaleRepository repository = mock(ImportazioneDocumentaleRepository.class);
        ImportazioneDocumentale elemento = new ImportazioneDocumentale();
        elemento.setStato(ImportazioneDocumentale.Stato.REGISTRATA);
        when(repository.findByIdForUpdate(11L)).thenReturn(Optional.of(elemento));
        CodaImportazioniService service = new CodaImportazioniService(
            mock(ImportazioneDocumentoService.class),
            mock(ImportazioneZipService.class),
            mock(ImportazioneAutomaticaService.class),
            repository,
            mock(DocumentoAmministrativoRepository.class),
            mock(StorageDocumentiService.class),
            new ObjectMapper()
        );

        assertThrows(ResponseStatusException.class, () -> service.ignora(11L));
        verify(repository, never()).save(any());
    }

    @Test
    void codaEscludeImportazioniGiaRegistrateEArchiviate() {
        ImportazioneDocumentaleRepository repository = mock(ImportazioneDocumentaleRepository.class);
        when(repository.findTop100ByStatoInOrderByCreatoIlDesc(List.of(
            ImportazioneDocumentale.Stato.DA_REVISIONARE,
            ImportazioneDocumentale.Stato.ERRORE
        ))).thenReturn(List.of());
        CodaImportazioniService service = new CodaImportazioniService(
            mock(ImportazioneDocumentoService.class), mock(ImportazioneZipService.class),
            mock(ImportazioneAutomaticaService.class), repository,
            mock(DocumentoAmministrativoRepository.class), mock(StorageDocumentiService.class), new ObjectMapper()
        );
        assertTrue(service.coda().isEmpty());
        verify(repository).findTop100ByStatoInOrderByCreatoIlDesc(List.of(
            ImportazioneDocumentale.Stato.DA_REVISIONARE,
            ImportazioneDocumentale.Stato.ERRORE
        ));
    }
}
