package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ImportazioneConfermaRequest;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneCodaView;
import com.example.gestionale_auto.amministrazione.dto.ImportazionePreview;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneZipElemento;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.repository.ImportazioneDocumentaleRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class CodaImportazioniService {
    private final ImportazioneDocumentoService parser;
    private final ImportazioneZipService zip;
    private final ImportazioneAutomaticaService automazione;
    private final ImportazioneDocumentaleRepository repository;
    private final StorageDocumentiService storage;
    private final ObjectMapper objectMapper;

    @Transactional
    public ImportazioneCodaView acquisisci(MultipartFile file) throws IOException {
        ImportazionePreview preview = parser.analizza(file);
        return salva(file, preview, null, true);
    }

    /**
     * Nessuna transazione batch: ogni repository.save apre/chiude la propria
     * transazione e il DOM/preview della singola fattura può essere rilasciato
     * prima che venga letta l'entry successiva.
     */
    public List<ImportazioneCodaView> acquisisciZip(MultipartFile archivio) throws IOException {
        List<ImportazioneCodaView> risultati = new java.util.ArrayList<>();
        zip.processa(archivio, voce -> {
            try {
                if (voce.preview() == null || voce.file() == null) {
                    risultati.add(salvaErrore(voce.nomeFile(), voce.errore()));
                } else {
                    risultati.add(salva(voce.file(), voce.preview(), null, false));
                }
            } catch (RuntimeException e) {
                Throwable causa = e;
                while (causa.getCause() != null && causa.getCause() != causa) causa = causa.getCause();
                log.warn("Importazione ZIP non completata: fase=archiviazione_entry, eccezione={}, causaRadice={}, httpStatus={}",
                    e.getClass().getSimpleName(), causa.getClass().getSimpleName(),
                    e instanceof ResponseStatusException response ? response.getStatusCode().value() : 0);
                String messaggio = e instanceof ResponseStatusException response && response.getReason() != null
                    ? response.getReason() : "Impossibile archiviare il file XML estratto: verificare i log tecnici Storage/DB.";
                risultati.add(salvaErrore(voce.nomeFile(), messaggio));
            }
        });
        return risultati;
    }

    @Transactional(readOnly = true)
    public List<ImportazioneCodaView> coda() {
        return repository.findTop100ByOrderByCreatoIlDesc().stream().map(this::vista).toList();
    }

    @Transactional
    public DocumentoAmministrativo conferma(Long id, ImportazioneConfermaRequest request) throws IOException {
        ImportazioneDocumentale elemento = repository.findByIdForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Importazione non trovata"));
        if (elemento.getStato() != ImportazioneDocumentale.Stato.DA_REVISIONARE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "L'importazione non è più disponibile per la conferma");
        }
        if (elemento.getPercorsoStorage() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Il file originale non è disponibile");
        }

        byte[] contenuto = storage.leggi(elemento.getPercorsoStorage());
        MultipartFile file = new FileMemoriaMultipartFile(
            elemento.getNomeOriginale(), elemento.getTipoContenuto(), contenuto
        );
        DocumentoAmministrativo documento = automazione.conferma(file, request);
        String percorsoTemporaneo = elemento.getPercorsoStorage();
        elemento.setPercorsoStorage(null);
        elemento.setStato(ImportazioneDocumentale.Stato.REGISTRATA);
        elemento.setDocumentoId(documento.getId());
        repository.save(elemento);
        storage.elimina(percorsoTemporaneo);
        return documento;
    }


    @Transactional
    public void ignora(Long id) {
        ImportazioneDocumentale elemento = repository.findByIdForUpdate(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Importazione non trovata"));
        if (elemento.getStato() != ImportazioneDocumentale.Stato.DA_REVISIONARE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "L'importazione non è più in revisione");
        }
        elemento.setStato(ImportazioneDocumentale.Stato.IGNORATA);
        repository.save(elemento);
    }

    @Transactional(readOnly = true)
    public byte[] pdfVerifica(Long id) throws IOException {
        ImportazioneDocumentale elemento = repository.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Importazione non trovata"));
        if (elemento.getStato() != ImportazioneDocumentale.Stato.DA_REVISIONARE
            || elemento.getPercorsoStorage() == null
            || !elemento.getNomeOriginale().toLowerCase(java.util.Locale.ROOT).endsWith(".xml")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "PDF di verifica disponibile solo per XML in revisione");
        }
        byte[] contenuto = storage.leggi(elemento.getPercorsoStorage());
        return parser.generaPdfVerificaXml(new FileMemoriaMultipartFile(
            elemento.getNomeOriginale(), elemento.getTipoContenuto(), contenuto
        ));
    }

    private ImportazioneCodaView salva(MultipartFile file, ImportazionePreview preview, String errore, boolean includiPreview) {
        try {
            String hash = sha256(file);
            var duplicato = repository.findFirstBySha256OrderByCreatoIlDesc(hash);
            if (duplicato.isPresent()) return vista(duplicato.get(), includiPreview);

            String percorso = storage.salva(file);
            try {
                ImportazioneDocumentale elemento = new ImportazioneDocumentale();
                elemento.setNomeOriginale(nomeSicuro(file.getOriginalFilename()));
                elemento.setTipoContenuto(file.getContentType() == null ? "application/octet-stream" : file.getContentType());
                elemento.setDimensioneBytes(file.getSize());
                elemento.setSha256(hash);
                elemento.setPercorsoStorage(percorso);
                elemento.setStato(ImportazioneDocumentale.Stato.DA_REVISIONARE);
                elemento.setAnteprimaJson(objectMapper.writeValueAsString(preview));
                elemento.setErrore(errore);
                return vista(repository.save(elemento), includiPreview);
            } catch (IOException | RuntimeException e) {
                storage.elimina(percorso);
                throw e;
            }
        } catch (IOException e) {
            throw new IllegalStateException("Impossibile archiviare l'importazione.", e);
        }
    }

    private ImportazioneCodaView salvaErrore(String nome, String errore) {
        ImportazioneDocumentale elemento = new ImportazioneDocumentale();
        elemento.setNomeOriginale(nomeSicuro(nome));
        elemento.setTipoContenuto("application/xml");
        elemento.setDimensioneBytes(0);
        elemento.setStato(ImportazioneDocumentale.Stato.ERRORE);
        elemento.setErrore(errore == null ? "File XML non leggibile." : errore);
        return vista(repository.save(elemento));
    }

    private ImportazioneCodaView vista(ImportazioneDocumentale elemento) {
        return vista(elemento, true);
    }

    private ImportazioneCodaView vista(ImportazioneDocumentale elemento, boolean includiPreview) {
        ImportazionePreview preview = null;
        if (includiPreview && elemento.getAnteprimaJson() != null && !elemento.getAnteprimaJson().isBlank()) {
            try {
                preview = objectMapper.readValue(elemento.getAnteprimaJson(), ImportazionePreview.class);
            } catch (IOException e) {
                throw new IllegalStateException("Anteprima importazione non leggibile.", e);
            }
        }
        return new ImportazioneCodaView(
            elemento.getId(), elemento.getNomeOriginale(), elemento.getStato().name(),
            preview, elemento.getErrore(), elemento.getDocumentoId(), elemento.getCreatoIl(),
            elemento.getSha256(), elemento.getDimensioneBytes()
        );
    }

    private String sha256(MultipartFile file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[32 * 1024];
            try (InputStream input = file.getInputStream()) {
                int letti;
                while ((letti = input.read(buffer)) != -1) digest.update(buffer, 0, letti);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 non disponibile", e);
        }
    }

    private String nomeSicuro(String nome) {
        if (nome == null || nome.isBlank()) return "documento";
        String sicuro = nome.replaceAll("[\\\\/\\p{Cntrl}]", "_");
        return sicuro.length() > 255 ? sicuro.substring(sicuro.length() - 255) : sicuro;
    }

    private static final class FileMemoriaMultipartFile implements MultipartFile {
        private final String nome;
        private final String tipo;
        private final byte[] contenuto;

        private FileMemoriaMultipartFile(String nome, String tipo, byte[] contenuto) {
            this.nome = nome;
            this.tipo = tipo == null ? "application/octet-stream" : tipo;
            this.contenuto = contenuto;
        }

        @Override public String getName() { return "file"; }
        @Override public String getOriginalFilename() { return nome; }
        @Override public String getContentType() { return tipo; }
        @Override public boolean isEmpty() { return contenuto.length == 0; }
        @Override public long getSize() { return contenuto.length; }
        @Override public byte[] getBytes() { return contenuto; }
        @Override public InputStream getInputStream() { return new java.io.ByteArrayInputStream(contenuto); }
        @Override public void transferTo(File dest) throws IOException { Files.write(dest.toPath(), contenuto); }
    }
}
