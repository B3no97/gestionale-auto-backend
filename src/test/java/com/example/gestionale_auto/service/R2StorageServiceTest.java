package com.example.gestionale_auto.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.example.gestionale_auto.config.R2StorageProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

class R2StorageServiceTest {
    private S3Client client;
    private R2StorageProperties properties;
    private R2StorageService service;

    @BeforeEach
    void setUp() {
        client = mock(S3Client.class);
        properties = new R2StorageProperties();
        properties.setImagesBucket("auto-images");
        properties.setUploadEnabled(true);
        properties.setDocumentsBucket("admin-documents");
        properties.setPublicBaseUrl("https://images.example.test");
        properties.setPresignedUrlTtlSeconds(300);
        service = new R2StorageService(client, mock(S3Presigner.class), properties);
    }

    @Test
    void uploadPubblicaImmagineSuBucketConfiguratoERitornaUrlPubblico() {
        String key = "auto-vetrina/12-fiat-panda-2018/12345_0.jpg";
        String url = service.uploadPublicImage(key, new byte[]{1, 2, 3}, "image/jpeg");

        assertEquals("https://images.example.test/" + key, url);
        var request = org.mockito.ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(client).putObject(request.capture(), any(RequestBody.class));
        assertEquals("auto-images", request.getValue().bucket());
        assertEquals(key, request.getValue().key());
        assertEquals("image/jpeg", request.getValue().contentType());
        assertEquals("public, max-age=31536000, immutable", request.getValue().cacheControl());
    }

    @Test
    void rifiutaNuoviUploadQuandoDisabilitatiMaMantieneIlRiconoscimentoDegliUrl() {
        properties.setUploadEnabled(false);
        String key = "auto-vetrina/12-fiat-panda-2018/12345_0.jpg";
        assertThrows(IllegalStateException.class,
            () -> service.uploadPublicImage(key, new byte[]{1}, "image/jpeg"));
        assertTrue(service.isPublicImageUrl("https://images.example.test/" + key));
    }

    @Test
    void riconosceSoloUrlPubbliciR2Gestiti() {
        String url = "https://images.example.test/auto-vetrina/12-fiat-panda-2018/12345_0.jpg";
        assertTrue(service.isPublicImageUrl(url));
        assertEquals("auto-vetrina/12-fiat-panda-2018/12345_0.jpg", service.extractPublicImageKey(url));
        assertFalse(service.isPublicImageUrl("https://elsewhere.test/auto-vetrina/12/12345_0.jpg"));
        assertFalse(service.isPublicImageUrl(url + "?width=600"));
    }

    @Test
    void rifiutaPercorsiFuoriDalleCartelleGestite() {
        assertThrows(IllegalArgumentException.class,
            () -> service.uploadPrivateDocument("../documento.pdf", new byte[]{1}, "application/pdf"));
        assertThrows(IllegalArgumentException.class,
            () -> service.uploadPublicImage("altro/file.jpg", new byte[]{1}, "image/jpeg"));
    }

    @Test
    void riconosceIlPrefissoDiCompatibilitaPerDocumentiR2() {
        String path = "r2:amministrazione/123e4567-e89b-12d3-a456-426614174000/fattura.pdf";
        assertEquals("amministrazione/123e4567-e89b-12d3-a456-426614174000/fattura.pdf",
            service.privateDocumentKey(path));
        assertNull(service.privateDocumentKey("amministrazione/123e4567-e89b-12d3-a456-426614174000/fattura.pdf"));
    }
}
