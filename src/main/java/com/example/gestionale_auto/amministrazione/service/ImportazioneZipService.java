package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ImportazionePreview;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneZipElemento;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.CMSException;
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
@Slf4j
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
                String nomeLower = nomeEntry.toLowerCase(Locale.ROOT);
                if (isMetadata(nomeLower)) continue;
                boolean firmato = nomeLower.endsWith(".xml.p7m");
                if (!firmato && !nomeLower.endsWith(".xml")) continue;
                if (risultati.size() >= MAX_XML_FILES) {
                    throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Puoi importare al massimo 100 fatture per archivio ZIP");
                }

                byte[] originale = leggiLimitato(zip, MAX_XML_BYTES);
                byte[] xml;
                try {
                    xml = firmato ? estraiXmlFirmato(originale) : originale;
                } catch (CMSException | IllegalArgumentException e) {
                    log.warn("Importazione ZIP: estrazione P7M fallita, fase=decapsulazione, eccezione={}, causaRadice={}",
                        e.getClass().getSimpleName(), causaRadice(e).getClass().getSimpleName());
                    risultati.add(new ImportazioneZipElemento(nomeEntry, normalizzato, null,
                        "File XML.p7m firmato non estraibile: contenuto CMS non supportato o non valido. Estrarre l'XML originale dal file firmato e importarlo separatamente."));
                    zip.closeEntry();
                    continue;
                }
                if (xml.length == 0 || xml.length > MAX_XML_BYTES) {
                    risultati.add(new ImportazioneZipElemento(nomeEntry, normalizzato, null,
                        "Il contenuto XML estratto dal file firmato è vuoto o supera il limite di 15 MB."));
                    zip.closeEntry();
                    continue;
                }
                totaleDecompresso += xml.length;
                if (totaleDecompresso > MAX_TOTAL_XML_BYTES) {
                    throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "I file XML estratti superano complessivamente 50 MB");
                }

                try {
                    String nomeXml = firmato ? nomeEntry.substring(0, nomeEntry.length() - 4) : nomeEntry;
                    ImportazionePreview preview = importazione.analizza(new ByteArrayMultipartFile(nomeXml, xml));
                    risultati.add(new ImportazioneZipElemento(nomeEntry, normalizzato, preview, null));
                } catch (ResponseStatusException | IOException e) {
                    int status = e instanceof ResponseStatusException response ? response.getStatusCode().value() : 0;
                    log.warn("Importazione ZIP: file fattura non elaborato, fase=parsing, eccezione={}, causaRadice={}, httpStatus={}",
                        e.getClass().getSimpleName(), causaRadice(e).getClass().getSimpleName(), status);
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
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Nell'archivio non sono presenti fatture XML: i file di metadati e gli altri allegati non vengono importati.");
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
                String nomeEntry = percorso.substring(percorso.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
                if (isMetadata(nomeEntry)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "I file di metadati AdE non sono fatture importabili");
                }
                boolean firmato = nomeEntry.endsWith(".xml.p7m");
                if (!firmato && !nomeEntry.endsWith(".xml")) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "L'elemento selezionato non è un XML FatturaPA");
                }
                if (contenuto != null) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Il percorso XML è duplicato nell'archivio");
                }
                byte[] originale = leggiLimitato(zip, MAX_XML_BYTES);
                try {
                    contenuto = firmato ? estraiXmlFirmato(originale) : originale;
                } catch (CMSException | IllegalArgumentException e) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "File XML.p7m firmato non estraibile: contenuto CMS non supportato o non valido");
                }
                if (contenuto.length == 0 || contenuto.length > MAX_XML_BYTES) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Il contenuto XML selezionato è vuoto o supera 15 MB");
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
        if (nomeFile.toLowerCase(Locale.ROOT).endsWith(".xml.p7m")) {
            nomeFile = nomeFile.substring(0, nomeFile.length() - 4);
        }
        return new ByteArrayMultipartFile(nomeFile, contenuto);
    }

    private Throwable causaRadice(Throwable errore) {
        Throwable causa = errore;
        while (causa.getCause() != null && causa.getCause() != causa) causa = causa.getCause();
        return causa;
    }

    private boolean isMetadata(String nomeLower) {
        return nomeLower.endsWith("_metadato.xml")
            || nomeLower.endsWith(".xml.p7m_metadato.xml");
    }

    /**
     * Estrae il contenuto incapsulato CMS/CAdES (P7M). L'estrazione non equivale
     * alla verifica crittografica della firma: VECTO conserva e importa l'XML,
     * ma non attesta validità, integrità o identità del firmatario.
     */
    private byte[] estraiXmlFirmato(byte[] contenuto) throws CMSException {
        CMSSignedData cms = new CMSSignedData(contenuto);
        if (cms.getSignedContent() == null) {
            throw new IllegalArgumentException("CMS senza contenuto incapsulato");
        }
        Object estratto = cms.getSignedContent().getContent();
        if (estratto instanceof byte[] bytes) return bytes;
        throw new IllegalArgumentException("Contenuto CMS in formato non supportato");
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
