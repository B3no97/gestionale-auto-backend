package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ImportazionePreview;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneZipElemento;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@Service
@RequiredArgsConstructor
public class ImportazioneZipService {
    private static final long MAX_ARCHIVE_BYTES = 20L * 1024 * 1024;
    private static final int MAX_ENTRIES = 500;
    private static final int MAX_XML_FILES = 100;
    private static final long MAX_XML_BYTES = 15L * 1024 * 1024;
    private static final long MAX_TOTAL_XML_BYTES = 50L * 1024 * 1024;

    private final ImportazioneDocumentoService importazione;

    public List<ImportazioneZipElemento> analizza(MultipartFile archivio) throws IOException {
        if (archivio == null || archivio.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seleziona un archivio ZIP");
        }
        if (archivio.getSize() > MAX_ARCHIVE_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "L'archivio ZIP non può superare 20 MB");
        }
        String nome = archivio.getOriginalFilename() == null ? "" : archivio.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (!nome.endsWith(".zip")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Carica un archivio ZIP scaricato da Fatture e Corrispettivi");
        }

        List<ImportazioneZipElemento> risultati = new ArrayList<>();
        long totaleDecompresso = 0;
        int numeroVoci = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archivio.getBytes()))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                numeroVoci++;
                if (numeroVoci > MAX_ENTRIES) {
                    throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "L'archivio contiene più di 500 elementi");
                }
                if (entry.isDirectory()) continue;
                String percorso = entry.getName() == null ? "" : entry.getName();
                String normalizzato = percorso.replace((char) 92, '/');
                if (normalizzato.startsWith("/") || normalizzato.matches("^[A-Za-z]:/.*")
                    || Path.of(normalizzato).isAbsolute()
                    || List.of(normalizzato.split("/")).contains("..")) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "L'archivio contiene un percorso non valido");
                }
                String nomeEntry = normalizzato.substring(normalizzato.lastIndexOf('/') + 1);
                if (!nomeEntry.toLowerCase(Locale.ROOT).endsWith(".xml")) continue;
                if (risultati.size() >= MAX_XML_FILES) {
                    throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Puoi importare al massimo 100 fatture per archivio ZIP");
                }

                byte[] xml = leggiLimitato(zip, MAX_XML_BYTES);
                totaleDecompresso += xml.length;
                if (totaleDecompresso > MAX_TOTAL_XML_BYTES) {
                    throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "I file XML estratti superano complessivamente 50 MB");
                }

                try {
                    ImportazionePreview preview = importazione.analizza(new ByteArrayMultipartFile(nomeEntry, xml));
                    risultati.add(new ImportazioneZipElemento(nomeEntry, normalizzato, preview, null));
                } catch (ResponseStatusException | IOException e) {
                    String messaggio = e instanceof ResponseStatusException response && response.getReason() != null
                        ? response.getReason() : "File XML non leggibile";
                    risultati.add(new ImportazioneZipElemento(nomeEntry, normalizzato, null, messaggio));
                }
                zip.closeEntry();
            }
        } catch (ResponseStatusException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Archivio ZIP non valido o danneggiato");
        }
        if (risultati.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nell'archivio non sono presenti file XML");
        }
        return risultati;
    }


    /**
     * Estrae un singolo XML già individuato nell'anteprima ZIP.
     * Il percorso completo viene usato come identificativo per evitare ambiguità
     * quando l'archivio contiene file con lo stesso nome in cartelle diverse.
     */
    public MultipartFile estrai(MultipartFile archivio, String percorsoEntry) throws IOException {
        if (archivio == null || archivio.isEmpty() || archivio.getSize() > MAX_ARCHIVE_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Archivio ZIP assente o non valido");
        }
        String nome = archivio.getOriginalFilename() == null ? "" : archivio.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (!nome.endsWith(".zip")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Carica un archivio ZIP valido");
        }
        if (percorsoEntry == null || percorsoEntry.isBlank() || percorsoEntry.length() > 1024) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Percorso XML non valido");
        }

        String richiesto = percorsoEntry.replace((char) 92, '/');
        if (richiesto.startsWith("/") || richiesto.matches("^[A-Za-z]:/.*")
            || Path.of(richiesto).isAbsolute() || List.of(richiesto.split("/")).contains("..")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Percorso XML non valido");
        }

        byte[] contenuto = null;
        int numeroVoci = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archivio.getBytes()))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++numeroVoci > MAX_ENTRIES) {
                    throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "L'archivio contiene più di 500 elementi");
                }
                if (entry.isDirectory()) continue;
                String percorso = entry.getName() == null ? "" : entry.getName().replace((char) 92, '/');
                if (percorso.startsWith("/") || percorso.matches("^[A-Za-z]:/.*")
                    || Path.of(percorso).isAbsolute() || List.of(percorso.split("/")).contains("..")) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "L'archivio contiene un percorso non valido");
                }
                if (!percorso.equals(richiesto)) continue;
                if (!percorso.toLowerCase(Locale.ROOT).endsWith(".xml")) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "L'elemento selezionato non è un XML");
                }
                if (contenuto != null) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Il percorso XML è duplicato nell'archivio");
                }
                contenuto = leggiLimitato(zip, MAX_XML_BYTES);
                if (contenuto.length == 0) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Il file XML selezionato è vuoto");
                }
                zip.closeEntry();
            }
        } catch (ResponseStatusException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Archivio ZIP non valido o danneggiato");
        }
        if (contenuto == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Il file XML selezionato non è più presente nell'archivio");
        }
        String nomeFile = richiesto.substring(richiesto.lastIndexOf('/') + 1);
        return new ByteArrayMultipartFile(nomeFile, contenuto);
    }

    private byte[] leggiLimitato(InputStream input, long limite) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        long totale = 0;
        int letti;
        while ((letti = input.read(buffer)) != -1) {
            totale += letti;
            if (totale > limite) {
                throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Un file XML nell'archivio supera 15 MB");
            }
            output.write(buffer, 0, letti);
        }
        return output.toByteArray();
    }

    private static final class ByteArrayMultipartFile implements MultipartFile {
        private final String filename;
        private final byte[] content;

        private ByteArrayMultipartFile(String filename, byte[] content) {
            this.filename = filename;
            this.content = content;
        }

        @Override public String getName() { return "file"; }
        @Override public String getOriginalFilename() { return filename; }
        @Override public String getContentType() { return "application/xml"; }
        @Override public boolean isEmpty() { return content.length == 0; }
        @Override public long getSize() { return content.length; }
        @Override public byte[] getBytes() { return content.clone(); }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(content); }
        @Override public void transferTo(File dest) throws IOException { java.nio.file.Files.write(dest.toPath(), content); }
    }
}
