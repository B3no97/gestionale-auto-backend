package com.example.gestionale_auto.service;

import com.example.gestionale_auto.config.R2StorageProperties;
import java.time.Duration;
import java.nio.file.Path;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "storage.r2", name = "enabled", havingValue = "true")
public class R2StorageService {
    private static final String IMAGE_PREFIX = "auto-vetrina/";
    private static final String PRIVATE_PREFIX = "amministrazione/";
    private final S3Client client;
    private final S3Presigner presigner;
    private final R2StorageProperties properties;

    public String uploadPublicImage(String key, byte[] bytes, String contentType) {
        requireUploadEnabled();
        requirePrefix(key, IMAGE_PREFIX);
        client.putObject(PutObjectRequest.builder().bucket(properties.getImagesBucket()).key(key)
            .contentType(contentType).cacheControl("public, max-age=31536000, immutable").build(),
            RequestBody.fromBytes(bytes));
        return publicImageUrl(key);
    }
    public String publicImageUrl(String key) {
        requirePrefix(key, IMAGE_PREFIX);
        String base = properties.getPublicBaseUrl();
        if (base == null || base.isBlank()) throw new IllegalStateException("R2_PUBLIC_BASE_URL is required for public images");
        return trimSlash(base) + "/" + key;
    }
    public String extractPublicImageKey(String url) {
        if (url == null || url.isBlank() || url.contains("?") || url.contains("#")) return null;
        String base = properties.getPublicBaseUrl();
        if (base == null || base.isBlank()) return null;
        String prefix = trimSlash(base) + "/";
        if (!url.startsWith(prefix)) return null;
        String key = url.substring(prefix.length());
        return key.matches("auto-vetrina/[a-z0-9-]+/[0-9]+_[0-9]+\\.(jpg|png|webp|gif|avif)") ? key : null;
    }
    public boolean isPublicImageUrl(String url) { return extractPublicImageKey(url) != null; }
    public void deletePublicImage(String url) {
        String key = extractPublicImageKey(url);
        if (key == null) throw new IllegalArgumentException("URL immagine R2 non gestito");
        client.deleteObject(DeleteObjectRequest.builder().bucket(properties.getImagesBucket()).key(key).build());
    }
    public boolean publicImageExists(String url) {
        String key = extractPublicImageKey(url);
        if (key == null) return false;
        try {
            client.headObject(HeadObjectRequest.builder().bucket(properties.getImagesBucket()).key(key).build());
            return true;
        } catch (software.amazon.awssdk.services.s3.model.S3Exception ex) {
            if (ex.statusCode() == 404) return false;
            throw ex;
        }
    }
    public void uploadPrivateDocument(String key, byte[] bytes, String contentType) {
        requireUploadEnabled();
        requirePrefix(key, PRIVATE_PREFIX);
        client.putObject(PutObjectRequest.builder().bucket(properties.getDocumentsBucket()).key(key)
            .contentType(contentType).build(), RequestBody.fromBytes(bytes));
    }
    public void uploadPrivateDocument(String key, Path file, String contentType) {
        requireUploadEnabled();
        requirePrefix(key, PRIVATE_PREFIX);
        client.putObject(PutObjectRequest.builder().bucket(properties.getDocumentsBucket()).key(key)
            .contentType(contentType).build(), RequestBody.fromFile(file));
    }
    public ResponseInputStream<GetObjectResponse> openPrivateDocument(String key) {
        requirePrefix(key, PRIVATE_PREFIX);
        return client.getObject(GetObjectRequest.builder().bucket(properties.getDocumentsBucket()).key(key).build());
    }
    public byte[] readPrivateDocument(String key) {
        requirePrefix(key, PRIVATE_PREFIX);
        ResponseBytes<GetObjectResponse> response = client.getObjectAsBytes(
            GetObjectRequest.builder().bucket(properties.getDocumentsBucket()).key(key).build());
        return response.asByteArray();
    }
    /** Read-only inventory for orphan audits; never deletes or mutates objects. */
    public java.util.List<String> listPrivateDocumentKeys() {
        return client.listObjectsV2Paginator(software.amazon.awssdk.services.s3.model.ListObjectsV2Request.builder()
                .bucket(properties.getDocumentsBucket()).prefix(PRIVATE_PREFIX).build())
            .contents().stream().map(software.amazon.awssdk.services.s3.model.S3Object::key).toList();
    }
    public void deletePrivateDocument(String key) {
        requirePrefix(key, PRIVATE_PREFIX);
        client.deleteObject(DeleteObjectRequest.builder().bucket(properties.getDocumentsBucket()).key(key).build());
    }
    public String presignPrivateDocument(String key) {
        requirePrefix(key, PRIVATE_PREFIX);
        var get = GetObjectRequest.builder().bucket(properties.getDocumentsBucket()).key(key)
            .responseContentDisposition("attachment").build();
        var request = GetObjectPresignRequest.builder().signatureDuration(Duration.ofSeconds(properties.getPresignedUrlTtlSeconds()))
            .getObjectRequest(get).build();
        return presigner.presignGetObject(request).url().toString();
    }
    public long presignedUrlTtlSeconds() { return properties.getPresignedUrlTtlSeconds(); }
    public String privateDocumentKey(String storedPath) {
        if (storedPath == null || !storedPath.startsWith("r2:")) return null;
        String key = storedPath.substring(3);
        return key.matches("amministrazione/[0-9a-fA-F-]{36}/[A-Za-z0-9._ -]{1,180}") ? key : null;
    }
    public boolean isUploadEnabled() { return properties.isUploadEnabled(); }

    private void requireUploadEnabled() {
        if (!properties.isUploadEnabled()) throw new IllegalStateException("R2 uploads are disabled");
    }

    private void requirePrefix(String key, String prefix) {
        if (key == null || !key.startsWith(prefix) || key.contains("..") || key.startsWith("/"))
            throw new IllegalArgumentException("Percorso storage non valido");
    }
    private String trimSlash(String value) { return value.replaceAll("/+$", ""); }
}
