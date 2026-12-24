/*
 * AutoVetrinaService.java - FIXED VERSION
 * ✅ Gestisce correttamente il caso "vetrina non trovata"
 */
package com.example.gestionale_auto.service;

import com.example.gestionale_auto.dto.*;
import com.example.gestionale_auto.exception.NotFoundException;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.model.AutoVetrina;
import com.example.gestionale_auto.model.AutoVetrinaImmagine;
import com.example.gestionale_auto.model.Categoria;
import com.example.gestionale_auto.repository.AutoRepository;
import com.example.gestionale_auto.repository.AutoVetrinaImmagineRepository;
import com.example.gestionale_auto.repository.AutoVetrinaRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class AutoVetrinaService {

    private final AutoVetrinaRepository vetrinaRepository;
    private final AutoVetrinaImmagineRepository immagineRepository;
    private final AutoRepository autoRepository;
    private final SupabaseStorageService storageService;
    private final RipubblicazioneSitoService ripubblicazioneSito;

    /**
     * Ottieni tutte le auto pubblicate nella vetrina (per frontend pubblico)
     */
    @Transactional(readOnly = true)
    public List<AutoVetrinaDTO> getTutte() {
        return vetrinaRepository.findAllConAutoOrderByAnnoDesc()
            .stream()
            .map(AutoVetrinaDTO::fromEntity)
            .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<AutoVetrinaDTO> getAllPubblicate() {
        return vetrinaRepository.findAllPubblicateOrderByAnnoDesc()
            .stream()
            .map(AutoVetrinaDTO::fromEntity)
            .collect(Collectors.toList());
    }

    /**
     * ✅ FIX: Ottieni dettaglio vetrina per ID
     * Ora ritorna Optional invece di lanciare eccezione
     */
    @Transactional(readOnly = true)
    public Optional<AutoVetrinaDTO> getById(Long autoId) {
        log.info("Getting vetrina for auto ID: {}", autoId);
        
        Optional<AutoVetrina> vetrinaOpt = vetrinaRepository.findByIdWithImmagini(autoId);
        
        if (vetrinaOpt.isEmpty()) {
            log.debug("Vetrina not found for auto ID: {}", autoId);
            return Optional.empty();
        }
        
        return Optional.of(AutoVetrinaDTO.fromEntity(vetrinaOpt.get()));
    }

    /**
     * Crea/Aggiorna vetrina + Upload immagini
     */
    @Transactional
    public AutoVetrinaDTO createOrUpdate(AutoVetrinaCreateRequest request, List<MultipartFile> files) throws IOException {
        // 1. Verifica auto esiste
        Auto auto = autoRepository.findById(request.getAutoId())
            .orElseThrow(() -> new RuntimeException("Auto non trovata"));

        // 2. Crea o aggiorna vetrina
        AutoVetrina vetrina = vetrinaRepository.findById(request.getAutoId())
            .orElse(new AutoVetrina());

        vetrina.setAuto(auto);
        vetrina.setDescrizione(request.getDescrizione());
        vetrina.setPrezzoVendita(request.getPrezzoVendita());
        vetrina.setPubblicata(request.getPubblicata());
        if (request.getCategoria() != null) {
            vetrina.setCategoria(request.getCategoria());
        }

        // 3. Upload immagini su Supabase
        if (files != null && !files.isEmpty()) {
            log.info("Uploading {} images for auto {}", files.size(), request.getAutoId());
            
            // Elimina vecchie immagini dal database
            immagineRepository.deleteAllByAutoId(request.getAutoId());
            vetrina.clearImmagini();

            // Upload nuove immagini
            List<String> imageUrls = storageService.uploadMultipleFiles(request.getAutoId(), cartellaFoto(request.getAutoId()), files);

            // Salva URL nel database
            for (int i = 0; i < imageUrls.size(); i++) {
                AutoVetrinaImmagine immagine = new AutoVetrinaImmagine();
                immagine.setUrlImmagine(imageUrls.get(i));
                immagine.setOrdine(i);
                immagine.setNomeFile(files.get(i).getOriginalFilename());
                immagine.setDimensioneBytes(files.get(i).getSize());
                
                vetrina.addImmagine(immagine);
            }

            // Imposta immagine principale se non specificata
            if (request.getImmaginePrincipale() == null && !imageUrls.isEmpty()) {
                vetrina.setImmaginePrincipale(imageUrls.get(0));
            }
        }

        if (request.getImmaginePrincipale() != null) {
            vetrina.setImmaginePrincipale(request.getImmaginePrincipale());
        }

        // 4. Salva nel database
        AutoVetrina saved = vetrinaRepository.save(vetrina);
        log.info("Vetrina saved for auto {}", saved.getAutoId());
        ripubblicazioneSito.richiediRipubblicazione();

        return AutoVetrinaDTO.fromEntity(saved);
    }

    /**
     * ✅ Salva solo dati vetrina (senza immagini)
     * Usato dal flusso frontend Angular
     */
    @Transactional
    public void saveVetrinaData(Long autoId, String descrizione, java.math.BigDecimal prezzoVendita,
                                String immaginePrincipale, Categoria categoria) {
        saveVetrinaData(autoId, descrizione, prezzoVendita, immaginePrincipale, categoria, null);
    }

    /**
     * Salva i dati dell'annuncio e, se indicata, la galleria: tutto o niente.
     * Un annuncio nuovo è pubblicato; uno esistente mantiene il suo stato (sospeso resta sospeso).
     */
    @Transactional
    public void saveVetrinaData(Long autoId, String descrizione, java.math.BigDecimal prezzoVendita,
                                String immaginePrincipale, Categoria categoria, List<String> immagini) {
        if (descrizione == null || descrizione.isBlank()) {
            throw new IllegalArgumentException("La descrizione è obbligatoria");
        }
        if (descrizione.length() > 2000) {
            throw new IllegalArgumentException("La descrizione può avere al massimo 2000 caratteri");
        }
        if (prezzoVendita == null || prezzoVendita.signum() <= 0) {
            throw new IllegalArgumentException("Il prezzo di vendita deve essere maggiore di zero");
        }
        List<String> galleria = null;
        if (immagini != null) {
            galleria = immagini.stream().filter(u -> u != null && !u.isBlank()).distinct().toList();
            if (galleria.isEmpty()) {
                throw new IllegalArgumentException("Serve almeno una foto");
            }
        }
        // Verifica auto esiste
        Auto auto = autoRepository.findById(autoId)
            .orElseThrow(() -> new NotFoundException("Auto non trovata"));

        // Crea o aggiorna vetrina
        AutoVetrina vetrina = vetrinaRepository.findById(autoId)
            .orElse(new AutoVetrina());

        vetrina.setAuto(auto);
        vetrina.setDescrizione(descrizione);
        vetrina.setPrezzoVendita(prezzoVendita);
        Set<String> urlRimossi = new LinkedHashSet<>();
        if (galleria == null) {
            vetrina.setImmaginePrincipale(immaginePrincipale);
        } else {
            immagineRepository.findByAutoVetrinaAutoIdOrderByOrdineAsc(autoId)
                .forEach(vecchia -> urlRimossi.add(vecchia.getUrlImmagine()));
            urlRimossi.add(vetrina.getImmaginePrincipale());
            urlRimossi.removeAll(galleria);
            immagineRepository.deleteAllByAutoId(autoId);
            vetrina.clearImmagini();
            for (int i = 0; i < galleria.size(); i++) {
                String url = galleria.get(i);
                AutoVetrinaImmagine immagine = new AutoVetrinaImmagine();
                immagine.setUrlImmagine(url);
                immagine.setOrdine(i + 1);
                immagine.setNomeFile(url.substring(url.lastIndexOf('/') + 1));
                immagine.setDimensioneBytes(0L);
                vetrina.addImmagine(immagine);
            }
            vetrina.setImmaginePrincipale(galleria.get(0));
        }
        // Categoria assente: nuova vetrina = AUTO (default dell'entità), esistente = invariata
        if (categoria != null) {
            vetrina.setCategoria(categoria);
        }

        vetrinaRepository.save(vetrina);
        log.info("Vetrina data saved for auto {}", autoId);
        eliminaDaStorage(urlRimossi);
        ripubblicazioneSito.richiediRipubblicazione();
    }

    /**
     * ✅ Salva galleria immagini da URL già caricati su Supabase
     * Usato dal flusso frontend Angular
     */
    @Transactional
    public void saveGalleriaImmaginiFromUrls(Long autoId, List<ImmagineGalleriaRequest> immagini) {
        AutoVetrina vetrina = vetrinaRepository.findById(autoId)
            .orElseThrow(() -> new NotFoundException("Vetrina non trovata"));

        // Foto che erano in galleria e non lo sono più: vanno tolte anche dallo storage (altrimenti restano orfane)
        Set<String> urlRimossi = new LinkedHashSet<>();
        immagineRepository.findByAutoVetrinaAutoIdOrderByOrdineAsc(autoId)
            .forEach(vecchia -> urlRimossi.add(vecchia.getUrlImmagine()));
        immagini.forEach(nuova -> urlRimossi.remove(nuova.getUrlImmagine()));
        String principale = vetrina.getImmaginePrincipale();

        // Elimina vecchie immagini dal database
        immagineRepository.deleteAllByAutoId(autoId);
        vetrina.clearImmagini();

        // Aggiungi nuove immagini
        for (ImmagineGalleriaRequest dto : immagini) {
            AutoVetrinaImmagine immagine = new AutoVetrinaImmagine();

            // ✅ FIX: Usa camelCase per i getter
            immagine.setUrlImmagine(dto.getUrlImmagine());        // ✅ era: dto.getUrl_immagine()
            immagine.setOrdine(dto.getOrdine());                   // ✅ OK
            immagine.setNomeFile(dto.getNomeFile());               // ✅ era: dto.getNome_file()
            immagine.setDimensioneBytes(dto.getDimensioneBytes() != null ? dto.getDimensioneBytes() : 0L);  // ✅ era: dto.getDimensione_bytes()

            vetrina.addImmagine(immagine);
        }

        vetrinaRepository.save(vetrina);
        log.info("Gallery saved for auto {} with {} images", autoId, immagini.size());
        // Cancella dallo storage solo dopo il salvataggio; la principale non si tocca.
        urlRimossi.remove(principale);
        eliminaDaStorage(urlRimossi);
        // Le immagini cambiano cosa mostra il sito: prima la galleria restava vecchia fino alla modifica successiva
        ripubblicazioneSito.richiediRipubblicazione();
    }

    /**
     * Salva solo galleria immagini (vecchio metodo, manteniamo per compatibilità)
     */
    @Transactional
    public void saveGalleriaImmagini(Long autoId, List<String> imageUrls) {
        AutoVetrina vetrina = vetrinaRepository.findById(autoId)
            .orElseThrow(() -> new RuntimeException("Vetrina non trovata"));

        // Elimina vecchie immagini
        immagineRepository.deleteAllByAutoId(autoId);
        vetrina.clearImmagini();

        // Aggiungi nuove immagini
        for (int i = 0; i < imageUrls.size(); i++) {
            AutoVetrinaImmagine immagine = new AutoVetrinaImmagine();
            immagine.setUrlImmagine(imageUrls.get(i));
            immagine.setOrdine(i);
            vetrina.addImmagine(immagine);
        }

        vetrinaRepository.save(vetrina);
    }

    /** Un errore dello storage non deve annullare la modifica già salvata. */
    private void eliminaDaStorage(Set<String> urls) {
        for (String url : urls) {
            if (url != null && !url.isBlank()) {
                try {
                    storageService.deleteFile(url);
                } catch (IOException e) {
                    log.warn("Foto rimossa dalla galleria ma non eliminata dallo storage", e);
                }
            }
        }
    }

    /**
     * Upload singola immagine
     */
    public String uploadSingleImage(Long autoId, MultipartFile file, int index) throws IOException {
        if (!autoRepository.existsById(autoId)) {
            throw new NotFoundException("Auto non trovata");
        }
        return storageService.uploadFile(autoId, cartellaFoto(autoId), file, index);
    }

    /** Nome della cartella delle foto: id, marca, modello e anno (es. "20-jeep-compass-2018"). */
    private String cartellaFoto(Long autoId) {
        return autoRepository.findById(autoId)
            .map(a -> SlugAuto.auto(autoId, a.getMarca(), a.getModello(), a.getAnnoImmatricolazione()))
            .orElse(String.valueOf(autoId));
    }

    /**
     * Elimina vetrina e immagini
     */
    @Transactional
    public void delete(Long autoId) throws IOException {
        if (!vetrinaRepository.existsByAutoId(autoId)) {
            throw new NotFoundException("Vetrina non trovata");
        }

        eliminaFotoDallaStorage(autoId);

        // Elimina dal database (CASCADE eliminerà anche le immagini)
        vetrinaRepository.deleteByAutoId(autoId);
        
        log.info("Vetrina deleted for auto {}", autoId);
        ripubblicazioneSito.richiediRipubblicazione();
    }

    /**
     * Elimina dallo storage i file registrati per l'annuncio (galleria e principale).
     * Si parte dagli URL salvati: le cartelle usate nel tempo non sono tutte uguali.
     * Non fa nulla se l'auto non ha vetrina.
     */
    public void eliminaFotoDallaStorage(Long autoId) throws IOException {
        Set<String> urlImmagini = new LinkedHashSet<>();
        immagineRepository.findByAutoVetrinaAutoIdOrderByOrdineAsc(autoId)
            .forEach(immagine -> urlImmagini.add(immagine.getUrlImmagine()));
        vetrinaRepository.findById(autoId)
            .ifPresent(vetrina -> urlImmagini.add(vetrina.getImmaginePrincipale()));
        for (String url : urlImmagini) {
            if (url != null && !url.isBlank()) {
                storageService.deleteFile(url);
            }
        }
    }

    /**
     * Verifica se auto ha vetrina
     */
    @Transactional(readOnly = true)
    public CheckVetrinaResponse checkHasVetrina(Long autoId) {
        boolean hasVetrina = vetrinaRepository.existsByAutoId(autoId);
        return new CheckVetrinaResponse(hasVetrina);
    }

    /**
     * Aggiorna stato pubblicazione
     */
    @Transactional
    public void updatePubblicata(Long autoId, boolean pubblicata) {
        AutoVetrina vetrina = vetrinaRepository.findById(autoId)
            .orElseThrow(() -> new NotFoundException("Vetrina non trovata"));
        
        vetrina.setPubblicata(pubblicata);
        vetrinaRepository.save(vetrina);
        ripubblicazioneSito.richiediRipubblicazione();
    }
}