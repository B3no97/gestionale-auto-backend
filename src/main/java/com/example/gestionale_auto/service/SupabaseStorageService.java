/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.example.gestionale_auto.service;

import com.example.gestionale_auto.config.SupabaseConfig;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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

    private final SupabaseConfig supabaseConfig;
    private final OkHttpClient httpClient = new OkHttpClient();

    /**
     * Upload singolo file su Supabase Storage
     */
    public String uploadFile(Long autoId, MultipartFile file, int index) throws IOException {
        // Genera nome file unico
        String timestamp = String.valueOf(System.currentTimeMillis());
        // Prima l'estensione veniva presa dal nome file: senza punto il metodo andava in errore,
        // e qualsiasi tipo di file (es. HTML o SVG) finiva nel bucket pubblico
        String contentType = file.getContentType() != null ? file.getContentType().toLowerCase() : null;
        String extension = contentType != null ? ESTENSIONI_IMMAGINE.get(contentType) : null;
        if (extension == null) {
            throw new IllegalArgumentException("Formato non supportato: sono ammesse solo immagini JPEG, PNG, WebP, GIF o AVIF");
        }
        
        String fileName = String.format("%d/%s_%d%s", autoId, timestamp, index, extension);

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
    public List<String> uploadMultipleFiles(Long autoId, List<MultipartFile> files) throws IOException {
        List<String> urls = new ArrayList<>();
        
        for (int i = 0; i < files.size(); i++) {
            String url = uploadFile(autoId, files.get(i), i);
            urls.add(url);
        }
        
        return urls;
    }

    /**
     * Elimina file singolo
     */
    public boolean deleteFile(String filePath) throws IOException {
        // Estrai il path relativo dall'URL pubblico se necessario
        String relativePath = extractRelativePath(filePath);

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
     * Elimina tutti i file di un'auto
     */
    public boolean deleteAllFilesForAuto(Long autoId) throws IOException {
        // Lista tutti i file nella cartella dell'auto
        String listUrl = supabaseConfig.getStorageUrl() + 
            "/object/list/" + supabaseConfig.getStorageBucket() + 
            "?prefix=" + autoId + "/";

        Request listRequest = new Request.Builder()
            .url(listUrl)
            .addHeader("Authorization", "Bearer " + supabaseConfig.getSupabaseKey())
            .addHeader("apikey", supabaseConfig.getSupabaseKey())
            .get()
            .build();

        try (Response response = httpClient.newCall(listRequest).execute()) {
            if (!response.isSuccessful()) {
                log.error("List files failed: {}", response.code());
                return false;
            }

            String responseBody = response.body().string();
            
            // Parse JSON response per ottenere lista file
            JsonObject jsonResponse = JsonParser.parseString(responseBody).getAsJsonObject();
            
            if (jsonResponse.has("error")) {
                log.error("Error listing files: {}", jsonResponse.get("error"));
                return false;
            }

            // Elimina ogni file
            if (jsonResponse.has("data") && jsonResponse.get("data").isJsonArray()) {
                jsonResponse.getAsJsonArray("data").forEach(fileElement -> {
                    try {
                        JsonObject fileObj = fileElement.getAsJsonObject();
                        String fileName = fileObj.get("name").getAsString();
                        String filePath = autoId + "/" + fileName;
                        deleteFile(filePath);
                    } catch (IOException e) {
                        log.error("Error deleting file", e);
                    }
                });
            }

            return true;
        }
    }

    /**
     * Ottieni URL pubblico per un file
     */
    public String getPublicUrl(String filePath) {
        return supabaseConfig.getPublicUrl(filePath);
    }

    /**
     * Verifica se file esiste
     */
    public boolean fileExists(String filePath) throws IOException {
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