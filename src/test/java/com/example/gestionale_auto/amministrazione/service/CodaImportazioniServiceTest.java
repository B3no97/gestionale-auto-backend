package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ImportazionePreview;
import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.repository.ImportazioneDocumentaleRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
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
            parser, zip, automazione, repository, storage, mapper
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
            parser, zip, automazione, repository, storage, new ObjectMapper()
        );

        service.ignora(10L);

        assertEquals(ImportazioneDocumentale.Stato.IGNORATA, elemento.getStato());
        verify(repository).save(elemento);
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
            mock(StorageDocumentiService.class),
            new ObjectMapper()
        );

        assertThrows(ResponseStatusException.class, () -> service.ignora(11L));
        verify(repository, never()).save(any());
    }
}
