package com.example.gestionale_auto.amministrazione.controller;

import com.example.gestionale_auto.amministrazione.service.ResetAdminAuthorizationService;
import com.example.gestionale_auto.amministrazione.service.ResetFisicoDocumentiService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import org.springframework.http.MediaType;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ResetFisicoDocumentiControllerTest {
    @Test
    void backupResponseUsesStreamingContractAndSignedCompletionProof() throws Exception {
        ResetFisicoDocumentiService reset = mock(ResetFisicoDocumentiService.class);
        ResetAdminAuthorizationService authorization = mock(ResetAdminAuthorizationService.class);
        ResetFisicoDocumentiController controller = new ResetFisicoDocumentiController(reset, authorization);
        when(reset.preparaBackupProof("preview-token")).thenReturn("signed-proof");
        doAnswer(invocation -> {
            OutputStream output = invocation.getArgument(2);
            output.write(new byte[] { 0x50, 0x4b, 0x03, 0x04 });
            return null;
        }).when(reset).backupTo(eq("preview-token"), eq("signed-proof"), any(OutputStream.class));

        var response = controller.backup("preview-token");
        assertEquals(MediaType.parseMediaType("application/zip"), response.getHeaders().getContentType());
        assertEquals(-1L, response.getHeaders().getContentLength());
        assertTrue(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)
            .contains("vecto-backup-documenti.zip"));
        assertEquals("signed-proof", response.getHeaders().getFirst("X-Vecto-Backup-Proof"));
        assertEquals("streaming-manifest-v2", response.getHeaders().getFirst("X-Vecto-Backup-Complete"));
        assertEquals("manifest.json", response.getHeaders().getFirst("X-Vecto-Backup-Manifest"));
        assertEquals("private, no-store, max-age=0", response.getHeaders().getCacheControl());
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        response.getBody().writeTo(output);
        assertArrayEquals(new byte[] { 0x50, 0x4b, 0x03, 0x04 }, output.toByteArray());
        verify(reset).backupTo(eq("preview-token"), eq("signed-proof"), any(OutputStream.class));
    }
}
