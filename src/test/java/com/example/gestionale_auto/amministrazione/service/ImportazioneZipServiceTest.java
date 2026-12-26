package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ImportazionePreview;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneZipElemento;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ImportazioneZipServiceTest {

    @Test
    void estraeSoloXmlEDelegaAnalisiFattura() throws Exception {
        ImportazioneDocumentoService parser = mock(ImportazioneDocumentoService.class);
        ImportazionePreview preview = new ImportazionePreview(
            "XML_FATTURAPA", "PARSING_XML", "FATTURA_ACQUISTO",
            Map.of(), Map.of(), Map.of(), List.of(), List.of(), List.of(), Map.of(), null, List.of()
        );
        when(parser.analizza(any(MultipartFile.class))).thenReturn(preview);
        ImportazioneZipService service = new ImportazioneZipService(parser);

        List<ImportazioneZipElemento> result = service.analizza(zip(
            "Fatture/IT01234567890_00001.xml", "<FatturaElettronica/>",
            "README.txt", "contenuto ignorato"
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
        MockMultipartFile archivio = zip("../fattura.xml", "<FatturaElettronica/>");

        assertThrows(ResponseStatusException.class, () -> service.analizza(archivio));
    }


    @Test
    void estraeIlFileXmlSelezionatoPerLaConfermaEConservaIlNomeOriginale() throws Exception {
        ImportazioneZipService service = new ImportazioneZipService(mock(ImportazioneDocumentoService.class));
        MockMultipartFile archivio = zip(
            "Fatture/A/fattura.xml", "<FatturaElettronica><Numero>A</Numero></FatturaElettronica>",
            "Fatture/B/fattura.xml", "<FatturaElettronica><Numero>B</Numero></FatturaElettronica>"
        );

        MultipartFile estratto = service.estrai(archivio, "Fatture/B/fattura.xml");

        assertEquals("fattura.xml", estratto.getOriginalFilename());
        assertTrue(new String(estratto.getBytes(), StandardCharsets.UTF_8).contains("<Numero>B</Numero>"));
    }

    @Test
    void rifiutaPercorsoEntryNonSicuroDuranteEstrazione() throws Exception {
        ImportazioneZipService service = new ImportazioneZipService(mock(ImportazioneDocumentoService.class));
        MockMultipartFile archivio = zip("fattura.xml", "<FatturaElettronica/>");

        assertThrows(ResponseStatusException.class, () -> service.estrai(archivio, "../fattura.xml"));
    }

    private MockMultipartFile zip(String... nomeContenuto) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (int i = 0; i < nomeContenuto.length; i += 2) {
                zip.putNextEntry(new ZipEntry(nomeContenuto[i]));
                zip.write(nomeContenuto[i + 1].getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return new MockMultipartFile("file", "fatture-agenzia-entrate.zip",
            "application/zip", bytes.toByteArray());
    }
}
