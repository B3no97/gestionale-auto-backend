package com.example.gestionale_auto.service;

import com.example.gestionale_auto.config.SupabaseConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class SupabaseStorageServiceR2CompatibilityTest {
    private SupabaseConfig config;
    private ObjectProvider<R2StorageService> provider;
    private R2StorageService r2;
    private SupabaseStorageService service;

    private static final String LEGACY_URL =
        "https://project.supabase.co/storage/v1/object/public/auto-images/"
            + "auto-vetrina/12-fiat-panda-2018/12345_0.jpg";
    private static final String R2_URL =
        "https://media.mc-auto.it/auto-vetrina/12-fiat-panda-2018/12345_0.jpg";

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        config = mock(SupabaseConfig.class);
        provider = mock(ObjectProvider.class);
        r2 = mock(R2StorageService.class);
        when(config.getStorageBucket()).thenReturn("auto-images");
        when(config.getPublicUrl("auto-vetrina/")).thenReturn(
            "https://project.supabase.co/storage/v1/object/public/auto-images/auto-vetrina/");
        when(provider.getIfAvailable()).thenReturn(r2);
        when(r2.publicImageUrl("auto-vetrina/12-fiat-panda-2018/12345_0.jpg")).thenReturn(R2_URL);
        when(r2.publicImageExists(R2_URL)).thenReturn(true);
        service = new SupabaseStorageService(config, provider);
    }

    @Test
    void mappaUrlLegacySullaCopiaR2SenzaCambiareIlRiferimentoPersistito() {
        assertEquals(R2_URL, service.getDisplayPublicUrl(LEGACY_URL));
        verify(r2).publicImageUrl("auto-vetrina/12-fiat-panda-2018/12345_0.jpg");
    }

    @Test
    void mantieneSupabasePerLeFotoCaricateDopoLaMigrazioneQuandoLaCopiaR2NonEsiste() {
        when(r2.publicImageExists(R2_URL)).thenReturn(false);
        assertEquals(LEGACY_URL, service.getDisplayPublicUrl(LEGACY_URL));
    }

    @Test
    void mantieneSupabaseSeLaVerificaR2Fallisce() {
        when(r2.publicImageExists(R2_URL)).thenThrow(new IllegalStateException("R2 unavailable"));
        assertEquals(LEGACY_URL, service.getDisplayPublicUrl(LEGACY_URL));
    }

    @Test
    void nonRiscriveUrlEsterniONonGestiti() {
        String external = "https://cdn.example.test/photo.jpg";
        String transformed = LEGACY_URL + "?width=600&quality=70";

        assertEquals(external, service.getDisplayPublicUrl(external));
        assertEquals(transformed, service.getDisplayPublicUrl(transformed));
        verify(r2, never()).publicImageUrl(anyString());
    }

    @Test
    void mantieneUrlLegacyQuandoR2NonEAbilitato() {
        when(provider.getIfAvailable()).thenReturn(null);
        assertEquals(LEGACY_URL, service.getDisplayPublicUrl(LEGACY_URL));
    }
}
