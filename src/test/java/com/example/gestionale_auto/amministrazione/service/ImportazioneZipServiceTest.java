package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ImportazionePreview;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneZipElemento;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ImportazioneZipServiceTest {

    @Test
    void elaboraInStreaming31Xml19P7mEIgnora50Metadati() throws Exception {
        ImportazioneDocumentoService parser = mock(ImportazioneDocumentoService.class);
        when(parser.analizza(any(MultipartFile.class))).thenReturn(preview());
        ImportazioneZipService service = new ImportazioneZipService(parser);
        MockMultipartFile archivio = zipSintetico();

        AtomicInteger callback = new AtomicInteger();
        List<MultipartFile> files = new ArrayList<>();
        ImportazioneZipService.Statistiche stats = service.processa(senzaGetBytes(archivio), voce -> {
            assertNotNull(voce.file());
            assertNotNull(voce.preview());
            assertTrue(voce.file().getSize() > 0);
            try (var temp = java.nio.file.Files.list(java.nio.file.Path.of(System.getProperty("java.io.tmpdir")))) {
                assertEquals(1L, temp.filter(path -> path.getFileName().toString().startsWith("vecto-zip-xml-")
                    || path.getFileName().toString().startsWith("vecto-zip-cms-")).count(),
                    "Deve esistere al massimo il solo XML corrente durante la callback");
            } catch (java.io.IOException e) {
                throw new AssertionError(e);
            }
            callback.incrementAndGet();
            files.add(voce.file());
        });

        assertEquals(100, stats.entries());
        assertEquals(50, stats.fileXml());
        assertEquals(50, stats.metadataIgnorati());
        assertEquals(50, stats.documentiAnalizzati());
        assertEquals(0, stats.errori());
        assertEquals(50, callback.get());
        assertTrue(stats.maxEntryBytes() < ImportazioneZipService.MAX_ENTRY_BYTES);
        verify(parser, times(50)).analizza(any(MultipartFile.class));
        // I file temporanei sono validi durante la callback; dopo il ritorno vengono eliminati.
        for (MultipartFile file : files) {
            assertThrows(Exception.class, file::getInputStream);
        }
        try (var temp = java.nio.file.Files.list(java.nio.file.Path.of(System.getProperty("java.io.tmpdir")))) {
            assertEquals(0L, temp.filter(path -> path.getFileName().toString().startsWith("vecto-zip-xml-")
                || path.getFileName().toString().startsWith("vecto-zip-cms-")).count(),
                "Tutti i file temporanei devono essere rimossi a fine batch");
        }
    }

    @Test
    void rifiutaEntrySingolaOltre15Mb() throws Exception {
        ImportazioneZipService service = new ImportazioneZipService(mock(ImportazioneDocumentoService.class));
        byte[] troppoGrande = new byte[(int) ImportazioneZipService.MAX_ENTRY_BYTES + 1];
        MockMultipartFile archivio = zip("fattura.xml", troppoGrande);

        ResponseStatusException errore = assertThrows(ResponseStatusException.class,
            () -> service.processa(archivio, voce -> fail("Non deve essere elaborata un'entry fuori limite")));
        assertEquals(413, errore.getStatusCode().value());
    }

    @Test
    void rifiutaRapportoCompressioneDaZipBomb() throws Exception {
        ImportazioneZipService service = new ImportazioneZipService(mock(ImportazioneDocumentoService.class));
        byte[] ripetuto = new byte[1024 * 1024];
        java.util.Arrays.fill(ripetuto, (byte) 'A');
        MockMultipartFile archivio = zip("allegato.bin", ripetuto);

        ResponseStatusException errore = assertThrows(ResponseStatusException.class,
            () -> service.processa(archivio, voce -> fail("Entry non XML non deve essere materializzata")));
        assertEquals(413, errore.getStatusCode().value());
    }

    @Test
    void estraeSoloXmlEDelegaAnalisiFattura() throws Exception {
        ImportazioneDocumentoService parser = mock(ImportazioneDocumentoService.class);
        ImportazionePreview preview = preview();
        when(parser.analizza(any(MultipartFile.class))).thenReturn(preview);
        ImportazioneZipService service = new ImportazioneZipService(parser);

        List<ImportazioneZipElemento> result = service.analizza(zip(
            "Fatture/IT01234567890_00001.xml", "<FatturaElettronica/>".getBytes(StandardCharsets.UTF_8),
            "README.txt", "contenuto ignorato".getBytes(StandardCharsets.UTF_8)
        ));

        assertEquals(1, result.size());
        assertEquals("IT01234567890_00001.xml", result.get(0).nomeFile());
        assertEquals("Fatture/IT01234567890_00001.xml", result.get(0).percorsoEntry());
        assertSame(preview, result.get(0).preview());
        assertNull(result.get(0).errore());
    }

    @Test
    void rifiutaPercorsiZipNonSicuri() throws Exception {
        ImportazioneZipService service = new ImportazioneZipService(mock(ImportazioneDocumentoService.class));
        MockMultipartFile archivio = zip("../fattura.xml", "<FatturaElettronica/>".getBytes(StandardCharsets.UTF_8));
        assertThrows(ResponseStatusException.class, () -> service.analizza(archivio));
    }

    @Test
    void estraeIlFileXmlSelezionatoPerLaConfermaEConservaIlNomeOriginale() throws Exception {
        ImportazioneZipService service = new ImportazioneZipService(mock(ImportazioneDocumentoService.class));
        MockMultipartFile archivio = zip(
            "Fatture/A/fattura.xml", "<FatturaElettronica><Numero>A</Numero></FatturaElettronica>".getBytes(StandardCharsets.UTF_8),
            "Fatture/B/fattura.xml", "<FatturaElettronica><Numero>B</Numero></FatturaElettronica>".getBytes(StandardCharsets.UTF_8)
        );
        MultipartFile estratto = service.estrai(archivio, "Fatture/B/fattura.xml");
        assertEquals("fattura.xml", estratto.getOriginalFilename());
        assertTrue(new String(estratto.getBytes(), StandardCharsets.UTF_8).contains("<Numero>B</Numero>"));
    }

    @Test
    void rifiutaPercorsoEntryNonSicuroDuranteEstrazione() throws Exception {
        ImportazioneZipService service = new ImportazioneZipService(mock(ImportazioneDocumentoService.class));
        MockMultipartFile archivio = zip("fattura.xml", "<FatturaElettronica/>".getBytes(StandardCharsets.UTF_8));
        assertThrows(ResponseStatusException.class, () -> service.estrai(archivio, "../fattura.xml"));
    }

    private ImportazionePreview preview() {
        return new ImportazionePreview("XML_FATTURAPA", "PARSING_XML", "FATTURA_ACQUISTO",
            Map.of(), Map.of(), Map.of(), List.of(), List.of(), List.of(), Map.of(), null, List.of());
    }

    private MockMultipartFile zipSintetico() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] p7m = cms("<FatturaElettronica><Numero>P7M</Numero></FatturaElettronica>");
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (int i = 0; i < 31; i++) {
                zip.putNextEntry(new ZipEntry("Fatture/fattura-" + i + ".xml"));
                zip.write(("<FatturaElettronica><Numero>" + i + "</Numero></FatturaElettronica>").getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            for (int i = 0; i < 19; i++) {
                zip.putNextEntry(new ZipEntry("Fatture/firmata-" + i + ".xml.p7m"));
                zip.write(p7m);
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

    private byte[] cms(String xml) throws Exception {
        CMSSignedDataGenerator generator = new CMSSignedDataGenerator();
        CMSSignedData signed = generator.generate(new CMSProcessableByteArray(xml.getBytes(StandardCharsets.UTF_8)), true);
        return signed.getEncoded();
    }

    private MockMultipartFile zip(String nome, byte[] contenuto) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry(nome));
            zip.write(contenuto);
            zip.closeEntry();
        }
        return new MockMultipartFile("file", "fatture-agenzia-entrate.zip", "application/zip", bytes.toByteArray());
    }

    private MockMultipartFile zip(String nome1, byte[] contenuto1, String nome2, byte[] contenuto2) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry(nome1)); zip.write(contenuto1); zip.closeEntry();
            zip.putNextEntry(new ZipEntry(nome2)); zip.write(contenuto2); zip.closeEntry();
        }
        return new MockMultipartFile("file", "fatture-agenzia-entrate.zip", "application/zip", bytes.toByteArray());
    }

    private MultipartFile senzaGetBytes(MockMultipartFile delegate) {
        return new MultipartFile() {
            @Override public String getName() { return delegate.getName(); }
            @Override public String getOriginalFilename() { return delegate.getOriginalFilename(); }
            @Override public String getContentType() { return delegate.getContentType(); }
            @Override public boolean isEmpty() { return delegate.isEmpty(); }
            @Override public long getSize() { return delegate.getSize(); }
            @Override public byte[] getBytes() { throw new AssertionError("Il batch non deve materializzare lo ZIP"); }
            @Override public InputStream getInputStream() throws java.io.IOException { return delegate.getInputStream(); }
            @Override public void transferTo(java.io.File dest) throws java.io.IOException { delegate.transferTo(dest); }
        };
    }
}
