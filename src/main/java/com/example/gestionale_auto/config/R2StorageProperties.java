package com.example.gestionale_auto.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "storage.r2")
public class R2StorageProperties {
    private boolean enabled;
    private boolean uploadEnabled = true;
    private String endpoint = "";
    private String region = "auto";
    private String accessKeyId = "";
    private String secretAccessKey = "";
    private String imagesBucket = "auto-images";
    private String documentsBucket = "admin-documents";
    private String publicBaseUrl = "";
    private long presignedUrlTtlSeconds = 300;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean isUploadEnabled() { return uploadEnabled; }
    public void setUploadEnabled(boolean uploadEnabled) { this.uploadEnabled = uploadEnabled; }
    public String getEndpoint() { return endpoint; }
    public void setEndpoint(String endpoint) { this.endpoint = endpoint; }
    public String getRegion() { return region; }
    public void setRegion(String region) { this.region = region; }
    public String getAccessKeyId() { return accessKeyId; }
    public void setAccessKeyId(String accessKeyId) { this.accessKeyId = accessKeyId; }
    public String getSecretAccessKey() { return secretAccessKey; }
    public void setSecretAccessKey(String secretAccessKey) { this.secretAccessKey = secretAccessKey; }
    public String getImagesBucket() { return imagesBucket; }
    public void setImagesBucket(String imagesBucket) { this.imagesBucket = imagesBucket; }
    public String getDocumentsBucket() { return documentsBucket; }
    public void setDocumentsBucket(String documentsBucket) { this.documentsBucket = documentsBucket; }
    public String getPublicBaseUrl() { return publicBaseUrl; }
    public void setPublicBaseUrl(String publicBaseUrl) { this.publicBaseUrl = publicBaseUrl; }
    public long getPresignedUrlTtlSeconds() { return presignedUrlTtlSeconds; }
    public void setPresignedUrlTtlSeconds(long value) { this.presignedUrlTtlSeconds = value; }
}
