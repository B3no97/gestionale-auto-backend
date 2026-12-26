package com.example.gestionale_auto.service;

import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.model.AutoVetrina;
import com.example.gestionale_auto.repository.AutoVetrinaRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SitemapServiceTest {

    @Mock private AutoVetrinaRepository vetrinaRepository;

    private AutoVetrina vetrina(long id, LocalDateTime modifica) {
        AutoVetrina v = new AutoVetrina();
        v.setAutoId(id);
        v.setDataModifica(modifica);
        return v;
    }

    @Test
    void contienePagineFisseESchedeDisponibili() {
        when(vetrinaRepository.findPubblicateAmmissibiliPerSitemap(org.mockito.ArgumentMatchers.any(java.time.LocalDate.class))).thenReturn(List.of(
            vetrina(7, LocalDateTime.of(2026, 12, 1, 10, 0)),
            vetrina(12, LocalDateTime.of(2026, 12, 15, 9, 30))));

        String xml = new SitemapService(vetrinaRepository, "https://mc-auto.it/").generaXml();

        assertTrue(xml.startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>"));
        assertTrue(xml.contains("<loc>https://mc-auto.it/home</loc>"));
        assertTrue(xml.contains("<loc>https://mc-auto.it/privacy</loc>"));
        assertTrue(xml.contains("<loc>https://mc-auto.it/home/auto/7</loc>"));
        assertTrue(xml.contains("<loc>https://mc-auto.it/home/auto/12</loc>"));
        // lo slash finale della base non genera doppi slash
        assertFalse(xml.contains("mc-auto.it//"));
    }

    @Test
    void laHomeHaLaDataDellUltimaModifica() {
        when(vetrinaRepository.findPubblicateAmmissibiliPerSitemap(org.mockito.ArgumentMatchers.any(java.time.LocalDate.class))).thenReturn(List.of(
            vetrina(7, LocalDateTime.of(2026, 12, 1, 10, 0)),
            vetrina(12, LocalDateTime.of(2026, 12, 15, 9, 30))));

        String xml = new SitemapService(vetrinaRepository, "https://mc-auto.it").generaXml();
        String home = xml.substring(xml.indexOf("/home</loc>"), xml.indexOf("</url>", xml.indexOf("/home</loc>")));

        assertTrue(home.contains("<lastmod>2026-12-15</lastmod>"));
        assertTrue(xml.contains("<lastmod>2026-12-01</lastmod>"));
    }

    @Test
    void senzaAutoDisponibiliRestanoLePagineFisseSenzaDataInventata() {
        when(vetrinaRepository.findPubblicateAmmissibiliPerSitemap(org.mockito.ArgumentMatchers.any(java.time.LocalDate.class))).thenReturn(List.of());

        String xml = new SitemapService(vetrinaRepository, "https://mc-auto.it").generaXml();

        assertTrue(xml.contains("<loc>https://mc-auto.it/home</loc>"));
        assertFalse(xml.contains("/home/auto/"));
        assertFalse(xml.contains("<lastmod>"));
    }

    @Test
    void usaLaDataDiPubblicazioneSeMancaQuellaDiModifica() {
        AutoVetrina v = vetrina(3, null);
        v.setDataPubblicazione(LocalDateTime.of(2026, 11, 20, 8, 0));
        when(vetrinaRepository.findPubblicateAmmissibiliPerSitemap(org.mockito.ArgumentMatchers.any(java.time.LocalDate.class))).thenReturn(List.of(v));

        String xml = new SitemapService(vetrinaRepository, "https://mc-auto.it").generaXml();

        assertTrue(xml.contains("<lastmod>2026-11-20</lastmod>"));
    }

    @Test
    void escapaICaratteriSpecialiDellaBase() {
        when(vetrinaRepository.findPubblicateAmmissibiliPerSitemap(org.mockito.ArgumentMatchers.any(java.time.LocalDate.class))).thenReturn(List.of());

        String xml = new SitemapService(vetrinaRepository, "https://esempio.it/?a=1&b=2").generaXml();

        assertTrue(xml.contains("https://esempio.it/?a=1&amp;b=2/home"));
    }

    @Test
    void leSchedeHannoLoSlugDescrittivoCheCoincideConQuelloDelSito() {
        Auto auto = new Auto();
        auto.setMarca("JEEP");
        auto.setModello("Compass 1.6 Mjt");
        auto.setAnnoImmatricolazione(2018);
        AutoVetrina v = vetrina(20, LocalDateTime.of(2026, 12, 1, 10, 0));
        v.setAuto(auto);
        when(vetrinaRepository.findPubblicateAmmissibiliPerSitemap(org.mockito.ArgumentMatchers.any(java.time.LocalDate.class))).thenReturn(List.of(v));

        String xml = new SitemapService(vetrinaRepository, "https://mc-auto.it").generaXml();

        assertTrue(xml.contains("<loc>https://mc-auto.it/home/auto/20-jeep-compass-1-6-mjt-2018</loc>"));
    }

    @Test
    void slugSenzaAccentiNeSimboli() {
        assertEquals("5-citroen-c3-picasso-1-6-hdi", SlugAuto.auto(5L, "Citroën", "C3 Picasso 1.6 HDi", 0));
        assertEquals("9", SlugAuto.auto(9L, "", null, null));
        assertEquals("20-jeep-compass-2018", SlugAuto.auto(20L, "Jeep", "Compass", 2018));
    }
}
