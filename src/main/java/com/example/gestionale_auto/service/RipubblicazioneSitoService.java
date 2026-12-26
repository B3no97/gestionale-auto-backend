package com.example.gestionale_auto.service;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Chiede a Vercel di ripubblicare il sito vetrina, così le pagine pre-generate
 * (home e schede auto) riflettono le modifiche fatte nel gestionale.
 *
 * - Disattivato se VERCEL_DEPLOY_HOOK_URL non è configurato (nessun effetto).
 * - Le richieste ravvicinate vengono raggruppate: dopo la prima si aspetta il ritardo
 *   configurato e si avvia una sola ripubblicazione, così non partono build inutili.
 * - Errori e timeout non bloccano mai il salvataggio; l'URL (che contiene il token)
 *   non viene mai scritto nei log.
 * - Non espone nessun endpoint: viene chiamato solo dal codice interno.
 */
@Service
@Slf4j
public class RipubblicazioneSitoService {

    private static final String PREFISSO_HOOK_VERCEL = "https://api.vercel.com/v1/integrations/deploy/";

    private final String hookUrl;
    private final long ritardoSecondi;
    private final HttpClient httpClient;
    private final ScheduledExecutorService executor;
    private final AtomicBoolean inAttesa = new AtomicBoolean(false);

    public RipubblicazioneSitoService(
            @Value("${site.deploy-hook-url:}") String hookUrl,
            @Value("${site.rebuild-delay-seconds:120}") long ritardoSecondi) {
        this.hookUrl = hookUrl == null ? "" : hookUrl.trim();
        this.ritardoSecondi = Math.max(0, ritardoSecondi);
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        this.executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "ripubblicazione-sito");
            t.setDaemon(true);
            return t;
        });
        if (!this.hookUrl.isEmpty() && !this.hookUrl.startsWith(PREFISSO_HOOK_VERCEL)) {
            log.warn("site.deploy-hook-url non è un Deploy Hook di Vercel: ripubblicazione disattivata");
        }
    }

    boolean isAbilitata() {
        return hookUrl.startsWith(PREFISSO_HOOK_VERCEL);
    }

    /**
     * Programma una ripubblicazione, se non ce n'è già una in attesa.
     * @return true se è stata programmata, false se disattivata o già in attesa
     */
    public boolean richiediRipubblicazione() {
        if (!isAbilitata() || !inAttesa.compareAndSet(false, true)) {
            return false;
        }
        try {
            executor.schedule(this::esegui, ritardoSecondi, TimeUnit.SECONDS);
        } catch (RuntimeException e) {
            inAttesa.set(false);
            log.warn("Ripubblicazione del sito non programmata: {}", e.getClass().getSimpleName());
            return false;
        }
        return true;
    }

    private void esegui() {
        // Da qui in poi una nuova modifica può programmare un'altra ripubblicazione
        inAttesa.set(false);
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(hookUrl))
                    .timeout(Duration.ofSeconds(15))
                    .POST(HttpRequest.BodyPublishers.noBody())
                    .build();
            int codice = httpClient.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (codice >= 200 && codice < 300) {
                log.info("Ripubblicazione del sito avviata (HTTP {})", codice);
            } else {
                log.warn("Ripubblicazione del sito rifiutata (HTTP {})", codice);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // Solo il tipo di errore: il messaggio potrebbe contenere l'URL con il token
            log.warn("Ripubblicazione del sito non riuscita: {}", e.getClass().getSimpleName());
        }
    }

    @PreDestroy
    void chiudi() {
        executor.shutdownNow();
    }
}
