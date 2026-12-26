/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.example.gestionale_auto.service;

import com.example.gestionale_auto.config.SupabaseConfig;
import org.springframework.beans.factory.ObjectProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class SupabaseStorageService {

    // Tipi ammessi e relativa estensione: il bucket è pubblico, quindi non si accetta altro che immagini
    private static final Map<String, String> ESTENSIONI_IMMAGINE = Map.of(
        "image/jpeg", ".jpg",
        "image/jpg", ".jpg",
        "image/png", ".png",
        "image/webp", ".webp",
        "image/gif", ".gif",
        "image/avif", ".avif"
    );

    private static final long DIMENSIONE_MASSIMA_BYTES = 20L * 1024 * 1024;

    private final SupabaseConfig supabaseConfig;
    private final ObjectProvider<R2StorageService> r2Storage;
    private final OkHttpClient httpClient = new OkHttpClient();

    /**
     * Upload singolo file sul provider storage configurato
     */
    public String uploadFile(Long autoId, MultipartFile file, int index) throws IOException {
        return uploadFile(autoId, String.valueOf(autoId), file, index);
    }

    /**
     * Upload singolo file nella cartella indicata (es. "20-jeep-compass-2018").
     * La cartella è già uno slug sicuro: lettere minuscole, cifre e trattini.
     */
    public String uploadFile(Long autoId, String cartella, MultipartFile file, int index) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Il file immagine è vuoto");
        }
        if (file.getSize() > DIMENSIONE_MASSIMA_BYTES) {
            throw new IllegalArgumentException("L'immagine non può superare 20 MB");
        }
        if (index < 0 || index >= 20) {
            throw new IllegalArgumentException("Indice immagine non valido");
        }
        if (cartella == null || !cartella.matches("[a-z0-9-]+")) {
            cartella = String.valueOf(autoId);
        }
        // Genera nome file unico
        String timestamp = String.valueOf(System.currentTimeMillis());
        // Prima l'estensione veniva presa dal nome file: senza punto il metodo andava in errore,
        // e qualsiasi tipo di file (es. HTML o SVG) finiva nel bucket pubblico
        String contentType = file.getContentType() != null ? file.getContentType().toLowerCase() : null;
        String extension = contentType != null ? ESTENSIONI_IMMAGINE.get(contentType) : null;
        if (extension == null) {
            throw new IllegalArgumentException("Formato non supportato: sono ammesse solo immagini JPEG, PNG, WebP, GIF o AVIF");
        }
        
        String fileName = String.format("auto-vetrina/%s/%s_%d%s", cartella, timestamp, index, extension);

        R2StorageService r2 = r2Storage.getIfAvailable();
        if (r2 != null && r2.isUploadEnabled()) {
            return r2.uploadPublicImage(fileName, file.getBytes(), contentType);
        }

        // Prepara request body
        RequestBody requestBody = RequestBody.create(
            file.getBytes(),
            MediaType.parse(contentType)
        );

        // Build URL
        String uploadUrl = supabaseConfig.getStorageUrl() + 
            "/object/" + supabaseConfig.getStorageBucket() + "/" + fileName;

        // Build request
        Request request = new Request.Builder()
            .url(uploadUrl)
            .addHeader("Authorization", "Bearer " + supabaseConfig.getSupabaseKey())
            .addHeader("apikey", supabaseConfig.getSupabaseKey())
            .addHeader("Content-Type", contentType)
            // Il nome contiene il timestamp: il file non cambia mai, quindi può restare in cache un anno
            .addHeader("cache-control", "max-age=31536000")
            .post(requestBody)
            .build();

        // Execute request
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                String errorBody = response.body() != null ? response.body().string() : "Unknown error";
                log.error("Upload failed: {} - {}", response.code(), errorBody);
                throw new IOException("Upload failed: " + response.code() + " - " + errorBody);
            }

            // Return public URL
            return supabaseConfig.getPublicUrl(fileName);
        }
    }

    /**
     * Upload multipli file
     */
    public List<String> uploadMultipleFiles(Long autoId, String cartella, List<MultipartFile> files) throws IOException {
        List<String> urls = new ArrayList<>();
        
        for (int i = 0; i < files.size(); i++) {
            String url = uploadFile(autoId, cartella, files.get(i), i);
            urls.add(url);
        }
        
        return urls;
    }

    /**
     * Elimina file singolo
     */
    public boolean deleteFile(String filePath) throws IOException {
        R2StorageService r2 = r2Storage.getIfAvailable();
        if (r2 != null && r2.isPublicImageUrl(filePath)) {
            r2.deletePublicImage(filePath);
            return true;
        }
        // Non cancellare URL esterni o path fuori dalla cartella gestita dall'applicazione.
        if (!isLegacyManagedPublicUrl(filePath)) {
            log.warn("URL non appartenente alla cartella vetrina gestita, non eliminato");
            return false;
        }
        // Le copie migrate vengono rimosse da R2; il riferimento originale resta legacy
        // e continua a essere cancellato dal bucket Supabase con il percorso autenticato.
        String relativePath = extractRelativePath(filePath);
        if (r2 != null) {
            String migratedUrl = r2.publicImageUrl(relativePath);
            try {
                r2.deletePublicImage(migratedUrl);
            } catch (RuntimeException e) {
                log.warn("Eliminazione della copia migrata R2 non riuscita: tipo={}", e.getClass().getSimpleName());
                throw new IOException("Impossibile eliminare la copia immagine R2", e);
            }
        }

        String deleteUrl = supabaseConfig.getStorageUrl() + 
            "/object/" + supabaseConfig.getStorageBucket() + "/" + relativePath;

        Request request = new Request.Builder()
            .url(deleteUrl)
            .addHeader("Authorization", "Bearer " + supabaseConfig.getSupabaseKey())
            .addHeader("apikey", supabaseConfig.getSupabaseKey())
            .delete()
            .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                log.error("Delete failed: {}", response.code());
                return false;
            }
            return true;
        }
    }

    /**
     * URL da restituire ai visitatori: gli URL Supabase legacy restano invariati nel DB,
     * ma puntano alla copia già migrata sul dominio pubblico R2 quando l'adapter è attivo.
     */
    public String getDisplayPublicUrl(String url) {
        if (url == null || url.isBlank()) return url;
        R2StorageService r2 = r2Storage.getIfAvailable();
        if (r2 == null || !isLegacyManagedPublicUrl(url)) return url;
        String migratedUrl = r2.publicImageUrl(extractRelativePath(url));
        try {
            // R2_UPLOAD_ENABLED può restare false dopo la migrazione: gli upload successivi
            // continuano allora su Supabase e non devono essere riscritti verso copie inesistenti.
            return r2.publicImageExists(migratedUrl) ? migratedUrl : url;
        } catch (RuntimeException e) {
            log.warn("Verifica copia immagine R2 non disponibile: tipo={}", e.getClass().getSimpleName());
            return url;
        }
    }

    /** Verifica che l'URL appartenga esattamente al bucket e alla cartella gestita. */
    public boolean isManagedPublicUrl(String url) {
        R2StorageService r2 = r2Storage.getIfAvailable();
        return (r2 != null && r2.isPublicImageUrl(url)) || isLegacyManagedPublicUrl(url);
    }

    private boolean isLegacyManagedPublicUrl(String url) {
        String prefix = supabaseConfig.getPublicUrl("auto-vetrina/");
        if (url == null || !url.startsWith(prefix) || url.contains("?") || url.contains("#")) {
            return false;
        }
        String relativePath = url.substring(prefix.length());
        return relativePath.matches("[a-z0-9-]+/[0-9]+_[0-9]+\\.(jpg|png|webp|gif|avif)");
    }

    /** Verifica che l'URL appartenga alla cartella di una specifica auto. */
    public boolean isManagedPublicUrlForAuto(String url, Long autoId) {
        if (!isManagedPublicUrl(url) || autoId == null) {
            return false;
        }
        R2StorageService r2 = r2Storage.getIfAvailable();
        String path;
        if (r2 != null && r2.isPublicImageUrl(url)) {
            path = r2.extractPublicImageKey(url).substring("auto-vetrina/".length());
        } else {
            String prefix = supabaseConfig.getPublicUrl("auto-vetrina/");
            path = url.substring(prefix.length());
        }
        return path.startsWith(autoId + "-") || path.startsWith(autoId + "/");
    }

    /**
     * Ottieni URL pubblico per un file
     */
    public String getPublicUrl(String filePath) {
        R2StorageService r2 = r2Storage.getIfAvailable();
        return r2 == null || !r2.isUploadEnabled() ? supabaseConfig.getPublicUrl(filePath) : r2.publicImageUrl(filePath);
    }

    /**
     * Verifica se file esiste
     */
    public boolean fileExists(String filePath) throws IOException {
        R2StorageService r2 = r2Storage.getIfAvailable();
        if (r2 != null && r2.isPublicImageUrl(filePath)) {
            return r2.publicImageExists(filePath);
        }
        if (r2 != null && isLegacyManagedPublicUrl(filePath)) {
            String migratedUrl = r2.publicImageUrl("auto-vetrina/" + extractRelativePath(filePath));
            if (r2.publicImageExists(migratedUrl)) return true;
        }
        String relativePath = extractRelativePath(filePath);
        
        String headUrl = supabaseConfig.getStorageUrl() + 
            "/object/" + supabaseConfig.getStorageBucket() + "/" + relativePath;

        Request request = new Request.Builder()
            .url(headUrl)
            .addHeader("Authorization", "Bearer " + supabaseConfig.getSupabaseKey())
            .addHeader("apikey", supabaseConfig.getSupabaseKey())
            .head()
            .build();

        try (Response response = httpClient.newCall(request).execute()) {
            return response.isSuccessful();
        }
    }

    /**
     * Helper: Estrae path relativo da URL pubblico
     */
    private String extractRelativePath(String urlOrPath) {
        if (urlOrPath.contains("/object/public/")) {
            // È un URL pubblico, estrai il path
            int startIndex = urlOrPath.indexOf("/object/public/" + supabaseConfig.getStorageBucket() + "/");
            if (startIndex != -1) {
                return urlOrPath.substring(startIndex + ("/object/public/" + supabaseConfig.getStorageBucket() + "/").length());
            }
        }
        // È già un path relativo
        return urlOrPath;
    }
}