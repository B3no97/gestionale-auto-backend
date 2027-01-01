package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.config.SupabaseConfig;
import com.example.gestionale_auto.service.R2StorageService;
import org.springframework.beans.factory.ObjectProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.FilterInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class StorageDocumentiService {
    private static final long MAX_BYTES = 15L * 1024 * 1024;
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
        .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(5, java.util.concurrent.TimeUnit.MINUTES)
        .callTimeout(10, java.util.concurrent.TimeUnit.MINUTES)
        .build();

    private final SupabaseConfig config;
    private final ObjectProvider<R2StorageService> r2Storage;

    @Value("${supabase.storage.admin-bucket:admin-documents}")
    private String bucket;

    public String salva(MultipartFile file) throws IOException {
        valida(file);
        String storageUrl = config.getStorageUrl();
        String storageKey = config.getSupabaseKey();
        R2StorageService r2 = r2Storage.getIfAvailable();
        boolean usaR2 = r2 != null && r2.isUploadEnabled();
        if (!usaR2 && (storageUrl == null || storageUrl.isBlank() || storageKey == null || storageKey.isBlank()
            || bucket == null || bucket.isBlank())) {
            log.error("Configurazione Storage documenti incompleta: urlPresente={}, chiavePresente={}, bucketPresente={}",
                storageUrl != null && !storageUrl.isBlank(), storageKey != null && !storageKey.isBlank(),
                bucket != null && !bucket.isBlank());
            throw new IOException("Configurazione Supabase Storage documenti incompleta (URL, chiave o bucket assente)");
        }

        String nome = nomeSicuro(file.getOriginalFilename());
        String path = "amministrazione/" + UUID.randomUUID() + "/" + nome;
        String contentType = file.getContentType() == null ? "application/octet-stream" : file.getContentType().toLowerCase(Locale.ROOT);
        Path temporaneo = Files.createTempFile("vecto-documento-", ".upload");
        try {
            file.transferTo(temporaneo.toFile());
            if (usaR2) {
                r2.uploadPrivateDocument(path, temporaneo, contentType);
                return "r2:" + path;
            }

            String url = storageUrl + "/object/" + bucket + "/" + path;
            Request request = new Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer " + storageKey)
                .addHeader("apikey", storageKey)
                .addHeader("Content-Type", contentType)
                .addHeader("x-upsert", "false")
                .post(RequestBody.create(MediaType.parse(contentType), temporaneo.toFile()))
                .build();

            try (Response response = HTTP.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    log.warn("Upload Storage documenti rifiutato: HTTP {}, bucket={}, dimensioneBytes={}, contentType={}",
                        response.code(), bucket, file.getSize(), contentType);
                    throw new IOException("Storage documenti non disponibile (HTTP " + response.code() + ")");
                }
            } catch (IOException e) {
                Throwable causa = e;
                while (causa.getCause() != null && causa.getCause() != causa) causa = causa.getCause();
                log.warn("Upload Storage documenti fallito: eccezione={}, causaRadice={}, bucketConfigurato={}, dimensioneBytes={}, contentType={}",
                    e.getClass().getSimpleName(), causa.getClass().getSimpleName(),
                    bucket != null && !bucket.isBlank(), file.getSize(), contentType);
                throw e;
            }
            return path;
        } finally {
            try { Files.deleteIfExists(temporaneo); }
            catch (IOException e) { log.warn("Pulizia upload temporaneo non riuscita: eccezione={}", e.getClass().getSimpleName()); }
        }
    }

    /** Apre lo stream dell'originale senza materializzare l'intero oggetto in heap. Il chiamante deve chiuderlo. */
    public InputStream apriStream(String path) throws IOException {
        R2StorageService r2 = r2Storage.getIfAvailable();
        if (path != null && path.startsWith("r2:")) {
            if (r2 == null) throw new IOException("R2 non è abilitato per questo allegato");
            String key = r2.privateDocumentKey(path);
            if (key == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Percorso allegato R2 non valido");
            return r2.openPrivateDocument(key);
        }
        if (path == null || !path.matches("amministrazione/[0-9a-fA-F-]{36}/[A-Za-z0-9._ -]{1,180}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Percorso allegato non valido");
        }
        String url = config.getStorageUrl() + "/object/" + bucket + "/" + path;
        Request request = new Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer " + config.getSupabaseKey())
            .addHeader("apikey", config.getSupabaseKey())
            .get()
            .build();
        try (Response response = HTTP.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                throw new IOException("Allegato non disponibile (HTTP " + response.code() + ")");
            }
            InputStream body = response.body().byteStream();
            return new FilterInputStream(body) {
                @Override public void close() throws IOException {
                    try { super.close(); } finally { response.close(); }
                }
            };
        }
    }

    /** Compatibilità per i flussi applicativi che richiedono ancora byte[]; il backup usa apriStream. */
    public byte[] leggi(String path) throws IOException {
        try (InputStream input = apriStream(path)) {
            return input.readAllBytes();
        }
    }

    public void elimina(String path) {
        try {
            eliminaStrict(path);
        } catch (Exception e) {
            log.warn("Eliminazione allegato non riuscita: eccezione={}", e.getClass().getSimpleName());
        }
    }

    /** Variante fail-fast per workflow amministrativi che devono rendicontare gli oggetti orfani. */
    public void eliminaStrict(String path) throws IOException {
        if (path == null || path.isBlank()) return;
        if (path.startsWith("r2:")) {
            R2StorageService r2 = r2Storage.getIfAvailable();
            String key = r2 == null ? null : r2.privateDocumentKey(path);
            if (key == null) throw new IOException("Storage R2 non disponibile o percorso non valido");
            r2.deletePrivateDocument(key);
            return;
        }
        if (!path.matches("amministrazione/[0-9a-fA-F-]{36}/[A-Za-z0-9._ -]{1,180}"))
            throw new IOException("Percorso storage legacy non valido");
        String url = config.getStorageUrl() + "/object/" + bucket + "/" + path;
        Request request = new Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer " + config.getSupabaseKey())
            .addHeader("apikey", config.getSupabaseKey())
            .delete()
            .build();
        try (Response response = HTTP.newCall(request).execute()) {
            // HTTP 404 è idempotente: l'oggetto è già assente.
            if (!response.isSuccessful() && response.code() != 404)
                throw new IOException("Storage delete HTTP " + response.code());
        }
    }

    public String presignedDownloadUrl(String storedPath) {
        if (storedPath == null || !storedPath.startsWith("r2:")) return null;
        R2StorageService r2 = r2Storage.getIfAvailable();
        if (r2 == null) return null;
        String key = r2.privateDocumentKey(storedPath);
        return key == null ? null : r2.presignPrivateDocument(key);
    }

    public long presignedDownloadTtlSeconds() {
        R2StorageService r2 = r2Storage.getIfAvailable();
        return r2 == null ? 0 : r2.presignedUrlTtlSeconds();
    }

    private void valida(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seleziona un file non vuoto");
        if (file.getSize() > MAX_BYTES) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Il file non può superare 15 MB");
        String nome = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        String type = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        byte[] prefix = new byte[256];
        int letti;
        try (InputStream input = file.getInputStream()) { letti = input.read(prefix); }
        if (letti < 0) letti = 0;
        boolean pdf = nome.endsWith(".pdf") && type.equals("application/pdf")
            && letti >= 5 && prefix[0] == '%' && prefix[1] == 'P' && prefix[2] == 'D' && prefix[3] == 'F' && prefix[4] == '-';
        String inizio = new String(prefix, 0, letti, java.nio.charset.StandardCharsets.UTF_8)
            .replace("\uFEFF", "").stripLeading();
        boolean xml = nome.endsWith(".xml")
            && (type.equals("application/xml") || type.equals("text/xml") || type.equals("application/octet-stream"))
            && inizio.startsWith("<");
        if (!pdf && !xml) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sono ammessi esclusivamente file PDF e XML validi");
    }

    private String nomeSicuro(String originale) {
        String nome = originale == null ? "documento" : originale.replaceAll("[^A-Za-z0-9._ -]", "_");
        nome = nome.replaceAll("\\s+", "_");
        return nome.length() > 180 ? nome.substring(nome.length() - 180) : nome;
    }
}
