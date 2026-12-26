package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ImportazionePreview;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneZipElemento;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.cms.CMSException;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.CMSSignedDataParser;
import org.bouncycastle.cms.CMSTypedStream;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@Service
@RequiredArgsConstructor
@Slf4j
public class ImportazioneZipService {
    static final long MAX_ARCHIVE_BYTES = 20L * 1024 * 1024;
    static final int MAX_ENTRIES = 500;
    static final int MAX_XML_FILES = 100;
    static final long MAX_ENTRY_BYTES = 5L * 1024 * 1024;
    static final long MAX_TOTAL_DECOMPRESSED_BYTES = 25L * 1024 * 1024;
    static final int MAX_COMPRESSION_RATIO = 100;
    private static final int BUFFER_SIZE = 32 * 1024;

    private final ImportazioneDocumentoService importazione;

    /**
     * Elabora un solo documento per volta. Il file temporaneo viene eliminato
     * prima di passare all'entry successiva; non viene mai conservata una lista
     * di byte[] o MultipartFile dell'intero archivio.
     */
    public Statistiche processa(MultipartFile archivio, Consumer<VoceZip> consumer) throws IOException {
        validaArchivio(archivio);
        Contatori contatori = new Contatori(archivio.getSize());
        try (InputStream source = new BufferedInputStream(archivio.getInputStream(), BUFFER_SIZE);
             ZipInputStream zip = new ZipInputStream(source)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++contatori.entries > MAX_ENTRIES) {
                    throw troppoGrande("L'archivio contiene più di 500 elementi");
                }
                if (entry.isDirectory()) {
                    zip.closeEntry();
                    continue;
                }

                String percorso = normalizzaEValidaPercorso(entry.getName());
                String nomeEntry = percorso.substring(percorso.lastIndexOf('/') + 1);
                String nomeLower = nomeEntry.toLowerCase(Locale.ROOT);
                boolean metadata = isMetadata(nomeLower);
                boolean firmato = nomeLower.endsWith(".xml.p7m");
                boolean xml = !firmato && nomeLower.endsWith(".xml");

                if (!metadata && !firmato && !xml) {
                    consumaSenzaMemorizzare(zip, contatori);
                    verificaRapporto(entry, contatori);
                    zip.closeEntry();
                    continue;
                }

                if (metadata) {
                    consumaSenzaMemorizzare(zip, contatori);
                    verificaRapporto(entry, contatori);
                    zip.closeEntry();
                    contatori.metadataIgnorati++;
                    continue;
                }

                if (++contatori.fileXml > MAX_XML_FILES) {
                    throw troppoGrande("Puoi importare al massimo 100 fatture per archivio ZIP");
                }

                Path contenuto = null;
                Path cms = null;
                try {
                    if (firmato) {
                        cms = Files.createTempFile("vecto-zip-cms-", ".p7m");
                        copiaLimitata(zip, cms, contatori);
                        verificaRapporto(entry, contatori);
                        zip.closeEntry();
                        contenuto = Files.createTempFile("vecto-zip-xml-", ".xml");
                        estraiXmlFirmato(cms, contenuto, contatori);
                        eliminaTemporaneo(cms);
                        cms = null;
                    } else {
                        contenuto = Files.createTempFile("vecto-zip-xml-", ".xml");
                        copiaLimitata(zip, contenuto, contatori);
                        verificaRapporto(entry, contatori);
                        zip.closeEntry();
                    }

                    String nomeXml = firmato ? nomeEntry.substring(0, nomeEntry.length() - 4) : nomeEntry;
                    PathMultipartFile file = new PathMultipartFile(nomeXml, contenuto);
                    try {
                        ImportazionePreview preview = importazione.analizza(file);
                        consumer.accept(new VoceZip(nomeEntry, percorso, file, preview, null));
                        contatori.documentiAnalizzati++;
                    } catch (ResponseStatusException | IOException e) {
                        int status = e instanceof ResponseStatusException response ? response.getStatusCode().value() : 0;
                        log.warn("Importazione ZIP: file non elaborato, fase=parsing, eccezione={}, httpStatus={}",
                            e.getClass().getSimpleName(), status);
                        consumer.accept(new VoceZip(nomeEntry, percorso, null, null,
                            e instanceof ResponseStatusException response && response.getReason() != null
                                ? response.getReason() : "File XML non leggibile"));
                        contatori.errori++;
                    }
                } catch (CMSException | OperatorCreationException | IllegalArgumentException e) {
                    log.warn("Importazione ZIP: estrazione P7M fallita, fase=decapsulazione, eccezione={}",
                        e.getClass().getSimpleName());
                    consumer.accept(new VoceZip(nomeEntry, percorso, null, null,
                        "File XML.p7m firmato non estraibile: contenuto CMS non supportato o non valido."));
                    contatori.errori++;
                } finally {
                    eliminaTemporaneo(contenuto);
                    eliminaTemporaneo(cms);
                }
                verificaRapportoGlobale(contatori);
                // Aiuta il GC a recuperare DOM, mappe e dati CMS prima della prossima entry.
                // Nessun riferimento al documento corrente viene mantenuto dal servizio.
            }
        } catch (ResponseStatusException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            log.warn("Importazione ZIP interrotta: fase=lettura_archivio, eccezione={}", e.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Archivio ZIP non valido o danneggiato");
        }
        if (contatori.fileXml == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Nell'archivio non sono presenti fatture XML: i file di metadati e gli altri allegati non vengono importati.");
        }
        log.info("Importazione ZIP completata: fase=analisi, entries={}, xml={}, metadataIgnorati={}, analizzati={}, errori={}, byteDecompressi={}",
            contatori.entries, contatori.fileXml, contatori.metadataIgnorati, contatori.documentiAnalizzati,
            contatori.errori, contatori.decompressi);
        return contatori.snapshot();
    }

    /** Anteprima compatibile: i risultati DTO restano in memoria, ma i contenuti XML no. */
    public List<ImportazioneZipElemento> analizza(MultipartFile archivio) throws IOException {
        List<ImportazioneZipElemento> risultati = new ArrayList<>();
        processa(archivio, voce -> risultati.add(new ImportazioneZipElemento(
            voce.nomeFile(), voce.percorsoEntry(), voce.preview(), voce.errore())));
        return risultati;
    }

    /**
     * Estrae un solo XML selezionato. È usato dal flusso di conferma manuale,
     * non dal batch ZIP; anche qui lo ZIP viene letto da InputStream, non getBytes().
     */
    public MultipartFile estrai(MultipartFile archivio, String percorsoEntry) throws IOException {
        validaArchivio(archivio);
        if (percorsoEntry == null || percorsoEntry.isBlank() || percorsoEntry.length() > 1024) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Percorso XML non valido");
        }
        String richiesto = normalizzaEValidaPercorso(percorsoEntry);
        byte[] contenuto = null;
        int entries = 0;
        int xmlFiles = 0;
        long totale = 0;
        try (InputStream source = new BufferedInputStream(archivio.getInputStream(), BUFFER_SIZE);
             ZipInputStream zip = new ZipInputStream(source)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > MAX_ENTRIES) throw troppoGrande("L'archivio contiene più di 500 elementi");
                if (entry.isDirectory()) { zip.closeEntry(); continue; }
                String percorso = normalizzaEValidaPercorso(entry.getName());
                String nomeLower = percorso.substring(percorso.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
                if (!isMetadata(nomeLower) && (nomeLower.endsWith(".xml") || nomeLower.endsWith(".xml.p7m"))
                    && ++xmlFiles > MAX_XML_FILES) {
                    throw troppoGrande("Puoi importare al massimo 100 fatture per archivio ZIP");
                }
                if (!percorso.equals(richiesto)) {
                    long primaEntry = totale;
                    totale = drena(zip, totale);
                    verificaRapportoEntry(entry, totale - primaEntry);
                    verificaRapportoTotale(archivio.getSize(), totale);
                    zip.closeEntry();
                    continue;
                }
                String nomeEntry = percorso.substring(percorso.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
                if (isMetadata(nomeEntry)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "I file di metadati AdE non sono fatture importabili");
                boolean firmato = nomeEntry.endsWith(".xml.p7m");
                if (!firmato && !nomeEntry.endsWith(".xml")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "L'elemento selezionato non è un XML FatturaPA");
                if (contenuto != null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Il percorso XML è duplicato nell'archivio");
                byte[] originale = leggiSingolaEntry(zip, MAX_ENTRY_BYTES);
                totale += originale.length;
                verificaRapportoEntry(entry, originale.length);
                verificaRapportoTotale(archivio.getSize(), totale);
                try {
                    contenuto = firmato ? estraiXmlFirmatoInMemoria(originale) : originale;
                } catch (CMSException | IllegalArgumentException e) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File XML.p7m firmato non estraibile");
                }
                if (contenuto.length == 0 || contenuto.length > MAX_ENTRY_BYTES) throw troppoGrande("Il contenuto XML selezionato è vuoto o supera 5 MB");
                if (firmato) totale += contenuto.length;
                verificaRapportoTotale(archivio.getSize(), totale);
                if (totale > MAX_TOTAL_DECOMPRESSED_BYTES) throw troppoGrande("I contenuti decompressi superano 25 MB");
                zip.closeEntry();
            }
        } catch (ResponseStatusException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Archivio ZIP non valido o danneggiato");
        }
        if (contenuto == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Il file XML selezionato non è più presente nell'archivio");
        String nomeFile = richiesto.substring(richiesto.lastIndexOf('/') + 1);
        if (nomeFile.toLowerCase(Locale.ROOT).endsWith(".xml.p7m")) nomeFile = nomeFile.substring(0, nomeFile.length() - 4);
        return new ByteArrayMultipartFile(nomeFile, contenuto);
    }

    private void estraiXmlFirmato(Path sorgente, Path destinazione, Contatori contatori)
            throws IOException, CMSException, OperatorCreationException {
        try (InputStream input = Files.newInputStream(sorgente);
             OutputStream output = Files.newOutputStream(destinazione)) {
            CMSSignedDataParser parser = new CMSSignedDataParser(
                new JcaDigestCalculatorProviderBuilder().build(), input);
            CMSTypedStream signedContent = parser.getSignedContent();
            if (signedContent == null) throw new IllegalArgumentException("CMS senza contenuto incapsulato");
            try (InputStream content = signedContent.getContentStream()) {
                copiaLimitata(content, output, contatori);
            }
            // Completa il parsing dei signer info senza eseguire una verifica crittografica.
            parser.getSignerInfos();
        }
        if (Files.size(destinazione) == 0) throw new IllegalArgumentException("CMS senza XML");
    }

    private void copiaLimitata(InputStream input, Path destinazione, Contatori contatori) throws IOException {
        try (OutputStream output = Files.newOutputStream(destinazione)) {
            copiaLimitata(input, output, contatori);
        }
    }

    private void copiaLimitata(InputStream input, OutputStream output, Contatori contatori) throws IOException {
        byte[] buffer = new byte[BUFFER_SIZE];
        long entryBytes = 0;
        int letti;
        while ((letti = input.read(buffer)) != -1) {
            entryBytes += letti;
            contatori.decompressi += letti;
            if (entryBytes > MAX_ENTRY_BYTES) throw troppoGrande("Un elemento ZIP supera il limite di 5 MB");
            if (contatori.decompressi > MAX_TOTAL_DECOMPRESSED_BYTES) throw troppoGrande("I contenuti decompressi superano 50 MB");
            output.write(buffer, 0, letti);
        }
        contatori.maxEntryBytes = Math.max(contatori.maxEntryBytes, entryBytes);
        verificaRapportoGlobale(contatori);
    }

    private void consumaSenzaMemorizzare(InputStream input, Contatori contatori) throws IOException {
        byte[] buffer = new byte[BUFFER_SIZE];
        long entryBytes = 0;
        int letti;
        while ((letti = input.read(buffer)) != -1) {
            entryBytes += letti;
            contatori.decompressi += letti;
            if (entryBytes > MAX_ENTRY_BYTES) throw troppoGrande("Un elemento ZIP supera il limite di 15 MB");
            if (contatori.decompressi > MAX_TOTAL_DECOMPRESSED_BYTES) throw troppoGrande("I contenuti decompressi superano 50 MB");
        }
        contatori.maxEntryBytes = Math.max(contatori.maxEntryBytes, entryBytes);
        verificaRapportoGlobale(contatori);
    }

    private long drena(InputStream input, long totale) throws IOException {
        byte[] buffer = new byte[BUFFER_SIZE];
        long entryBytes = 0;
        int letti;
        while ((letti = input.read(buffer)) != -1) {
            entryBytes += letti;
            totale += letti;
            if (entryBytes > MAX_ENTRY_BYTES || totale > MAX_TOTAL_DECOMPRESSED_BYTES) throw troppoGrande("Limite dimensionale archivio superato");
        }
        return totale;
    }

    private byte[] leggiSingolaEntry(InputStream input, long limite) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[BUFFER_SIZE];
        long totale = 0;
        int letti;
        while ((letti = input.read(buffer)) != -1) {
            totale += letti;
            if (totale > limite) throw troppoGrande("Un file XML nell'archivio supera 15 MB");
            output.write(buffer, 0, letti);
        }
        return output.toByteArray();
    }

    private byte[] estraiXmlFirmatoInMemoria(byte[] contenuto) throws CMSException {
        CMSSignedData cms = new CMSSignedData(contenuto);
        if (cms.getSignedContent() == null) throw new IllegalArgumentException("CMS senza contenuto incapsulato");
        Object estratto = cms.getSignedContent().getContent();
        if (estratto instanceof byte[] bytes) return bytes;
        throw new IllegalArgumentException("Contenuto CMS in formato non supportato");
    }

    private void verificaRapporto(ZipEntry entry, Contatori contatori) {
        long compressed = entry.getCompressedSize();
        long expanded = entry.getSize();
        verificaRapportoEntry(entry, expanded);
        verificaRapportoGlobale(contatori);
    }

    private void verificaRapportoEntry(ZipEntry entry, long expandedBytes) {
        long compressed = entry.getCompressedSize();
        if (compressed > 0 && expandedBytes > compressed * (long) MAX_COMPRESSION_RATIO) {
            throw troppoGrande("Rapporto di compressione ZIP non consentito");
        }
    }

    private void verificaRapportoTotale(long archiveBytes, long expandedBytes) {
        if (archiveBytes > 0 && expandedBytes > archiveBytes * (long) MAX_COMPRESSION_RATIO) {
            throw troppoGrande("Rapporto di compressione complessivo ZIP non consentito");
        }
    }

    private void verificaRapportoGlobale(Contatori contatori) {
        verificaRapportoTotale(contatori.archiveBytes, contatori.decompressi);
    }

    private void validaArchivio(MultipartFile archivio) {
        if (archivio == null || archivio.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seleziona un archivio ZIP");
        if (archivio.getSize() > MAX_ARCHIVE_BYTES) throw troppoGrande("L'archivio ZIP non può superare 20 MB");
        String nome = archivio.getOriginalFilename() == null ? "" : archivio.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (!nome.endsWith(".zip")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Carica un archivio ZIP scaricato da Fatture e Corrispettivi");
    }

    private String normalizzaEValidaPercorso(String value) {
        String percorso = value == null ? "" : value.replace((char) 92, '/');
        if (percorso.isBlank() || percorso.startsWith("/") || percorso.matches("^[A-Za-z]:/.*")
            || Path.of(percorso).isAbsolute() || List.of(percorso.split("/")).contains("..")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "L'archivio contiene un percorso non valido");
        }
        return percorso;
    }

    private boolean isMetadata(String nomeLower) {
        return nomeLower.endsWith("_metadato.xml") || nomeLower.endsWith(".xml.p7m_metadato.xml");
    }

    private void eliminaTemporaneo(Path path) {
        if (path == null) return;
        try { Files.deleteIfExists(path); }
        catch (IOException e) { log.warn("Pulizia file temporaneo ZIP non riuscita: eccezione={}", e.getClass().getSimpleName()); }
    }

    private ResponseStatusException troppoGrande(String messaggio) {
        return new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, messaggio);
    }

    public record VoceZip(String nomeFile, String percorsoEntry, MultipartFile file,
                          ImportazionePreview preview, String errore) {}
    public record Statistiche(int entries, int fileXml, int metadataIgnorati, int documentiAnalizzati,
                              int errori, long byteDecompressi, long maxEntryBytes) {}

    private static final class Contatori {
        private final long archiveBytes;
        private int entries;
        private int fileXml;
        private int metadataIgnorati;
        private int documentiAnalizzati;
        private int errori;
        private long decompressi;
        private long maxEntryBytes;
        private Contatori(long archiveBytes) { this.archiveBytes = archiveBytes; }
        private Statistiche snapshot() {
            return new Statistiche(entries, fileXml, metadataIgnorati, documentiAnalizzati, errori, decompressi, maxEntryBytes);
        }
    }

    private static final class PathMultipartFile implements MultipartFile {
        private final String filename;
        private final Path path;
        private PathMultipartFile(String filename, Path path) { this.filename = filename; this.path = path; }
        @Override public String getName() { return "file"; }
        @Override public String getOriginalFilename() { return filename; }
        @Override public String getContentType() { return "application/xml"; }
        @Override public boolean isEmpty() { return getSize() == 0; }
        @Override public long getSize() {
            try { return Files.size(path); }
            catch (IOException e) { throw new IllegalStateException("File temporaneo ZIP non disponibile", e); }
        }
        @Override public byte[] getBytes() throws IOException { return Files.readAllBytes(path); }
        @Override public InputStream getInputStream() throws IOException { return Files.newInputStream(path); }
        @Override public void transferTo(File dest) throws IOException { Files.copy(path, dest.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
    }

    private static final class ByteArrayMultipartFile implements MultipartFile {
        private final String filename;
        private final byte[] content;
        private ByteArrayMultipartFile(String filename, byte[] content) { this.filename = filename; this.content = content; }
        @Override public String getName() { return "file"; }
        @Override public String getOriginalFilename() { return filename; }
        @Override public String getContentType() { return "application/xml"; }
        @Override public boolean isEmpty() { return content.length == 0; }
        @Override public long getSize() { return content.length; }
        @Override public byte[] getBytes() { return content; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(content); }
        @Override public void transferTo(File dest) throws IOException { Files.write(dest.toPath(), content); }
    }
}
