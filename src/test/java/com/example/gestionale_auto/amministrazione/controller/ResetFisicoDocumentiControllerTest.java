package com.example.gestionale_auto.amministrazione.controller;

import com.example.gestionale_auto.amministrazione.service.ResetAdminAuthorizationService;
import com.example.gestionale_auto.amministrazione.service.ResetFisicoDocumentiService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ResetFisicoDocumentiControllerTest {
    @Test
    void backupResponseExposesStableDownloadHeadersForCompleteAndIncompleteArchives() {
        ResetFisicoDocumentiService reset = mock(ResetFisicoDocumentiService.class);
        ResetAdminAuthorizationService authorization = mock(ResetAdminAuthorizationService.class);
        ResetFisicoDocumentiController controller = new ResetFisicoDocumentiController(reset, authorization);
        byte[] zip = new byte[] { 0x50, 0x4b, 0x03, 0x04, 1, 2 };
        when(reset.backup("preview-token")).thenReturn(zip);
        when(reset.hashBackup(zip)).thenReturn("a".repeat(64));
        when(reset.backupCompleto(zip)).thenReturn(false);

        var response = controller.backup("preview-token");

        assertEquals(MediaType.parseMediaType("application/zip"), response.getHeaders().getContentType());
        assertEquals(zip.length, response.getHeaders().getContentLength());
        assertTrue(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)
            .contains("vecto-backup-documenti.zip"));
        assertEquals("a".repeat(64), response.getHeaders().getFirst("X-Vecto-Backup-SHA256"));
        assertEquals("false", response.getHeaders().getFirst("X-Vecto-Backup-Complete"));
        assertEquals("private, no-store, max-age=0", response.getHeaders().getCacheControl());
        assertArrayEquals(zip, response.getBody().getByteArray());
    }
}
