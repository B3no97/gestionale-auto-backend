package com.example.gestionale_auto.config;

import java.net.URI;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.Assert;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Configuration
@EnableConfigurationProperties(R2StorageProperties.class)
@ConditionalOnProperty(prefix = "storage.r2", name = "enabled", havingValue = "true")
public class R2StorageConfiguration {
    @Bean(destroyMethod = "close")
    public S3Client r2S3Client(R2StorageProperties properties) {
        validate(properties);
        return S3Client.builder().endpointOverride(URI.create(properties.getEndpoint()))
            .region(Region.of(properties.getRegion())).credentialsProvider(credentials(properties))
            .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build()).build();
    }
    @Bean(destroyMethod = "close")
    public S3Presigner r2S3Presigner(R2StorageProperties properties) {
        validate(properties);
        return S3Presigner.builder().endpointOverride(URI.create(properties.getEndpoint()))
            .region(Region.of(properties.getRegion())).credentialsProvider(credentials(properties))
            .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build()).build();
    }
    private StaticCredentialsProvider credentials(R2StorageProperties p) {
        return StaticCredentialsProvider.create(AwsBasicCredentials.create(p.getAccessKeyId(), p.getSecretAccessKey()));
    }
    private void validate(R2StorageProperties p) {
        Assert.hasText(p.getEndpoint(), "R2_ENDPOINT is required when R2 storage is enabled");
        Assert.hasText(p.getAccessKeyId(), "R2_ACCESS_KEY_ID is required when R2 storage is enabled");
        Assert.hasText(p.getSecretAccessKey(), "R2_SECRET_ACCESS_KEY is required when R2 storage is enabled");
        Assert.hasText(p.getImagesBucket(), "R2_IMAGES_BUCKET is required");
        Assert.hasText(p.getDocumentsBucket(), "R2_DOCUMENTS_BUCKET is required");
        Assert.hasText(p.getPublicBaseUrl(), "R2_PUBLIC_BASE_URL is required when R2 storage is enabled");
        Assert.isTrue(p.getPresignedUrlTtlSeconds() > 0 && p.getPresignedUrlTtlSeconds() <= 3600,
            "R2 presigned URL TTL must be between 1 and 3600 seconds");
    }
}
