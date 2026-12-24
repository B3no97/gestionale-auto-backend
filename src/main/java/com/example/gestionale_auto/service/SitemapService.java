package com.example.gestionale_auto.service;

import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.model.AutoVetrina;
import com.example.gestionale_auto.repository.AutoVetrinaRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Genera la sitemap XML del sito pubblico: pagine fisse e schede delle auto disponibili.
 * Le auto vendute o non pubblicate non compaiono, così Google smette di proporle.
 */
@Service
public class SitemapService {

    private final AutoVetrinaRepository vetrinaRepository;
    private final String baseUrl;

    public SitemapService(AutoVetrinaRepository vetrinaRepository,
                          @Value("${site.public-url:https://mc-auto.it}") String baseUrl) {
        this.vetrinaRepository = vetrinaRepository;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    @Transactional(readOnly = true)
    public String generaXml() {
        List<AutoVetrina> disponibili = vetrinaRepository.findPubblicateAmmissibiliPerSitemap(RegoleVetrina.dataLimiteVenditeRecenti());

        StringBuilder xml = new StringBuilder(512 + disponibili.size() * 160);
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
           .append("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");

        // La home cambia con le schede: la sua data è quella dell'ultima modifica
        aggiungi(xml, "/home", ultimaModifica(disponibili), "daily", "1.0");
        aggiungi(xml, "/privacy", null, "yearly", "0.3");

        for (AutoVetrina v : disponibili) {
            aggiungi(xml, "/home/auto/" + slug(v), dataModifica(v), "weekly", "0.8");
        }

        return xml.append("</urlset>\n").toString();
    }

    /** Indirizzo descrittivo della scheda, uguale a quello del sito (id + marca, modello, anno) */
    private String slug(AutoVetrina v) {
        Auto auto = v.getAuto();
        return auto == null
            ? String.valueOf(v.getAutoId())
            : SlugAuto.auto(v.getAutoId(), auto.getMarca(), auto.getModello(), auto.getAnnoImmatricolazione());
    }

    private void aggiungi(StringBuilder xml, String path, LocalDate lastmod, String changefreq, String priority) {
        xml.append("  <url>\n")
           .append("    <loc>").append(escape(baseUrl + path)).append("</loc>\n");
        if (lastmod != null) {
            xml.append("    <lastmod>").append(lastmod).append("</lastmod>\n");
        }
        xml.append("    <changefreq>").append(changefreq).append("</changefreq>\n")
           .append("    <priority>").append(priority).append("</priority>\n")
           .append("  </url>\n");
    }

    private LocalDate dataModifica(AutoVetrina v) {
        LocalDateTime data = v.getDataModifica() != null ? v.getDataModifica() : v.getDataPubblicazione();
        return data != null ? data.toLocalDate() : null;
    }

    private LocalDate ultimaModifica(List<AutoVetrina> vetrine) {
        return vetrine.stream()
            .map(this::dataModifica)
            .filter(d -> d != null)
            .max(LocalDate::compareTo)
            .orElse(null);
    }

    private String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }
}
