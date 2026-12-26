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
import com.example.gestionale_auto.repository.MovimentoRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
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
    private final MovimentoRepository movimentoRepository;
    private final SupabaseStorageService storageService;
    private final RipubblicazioneSitoService ripubblicazioneSito;

    /**
     * Ottieni tutte le auto pubblicate nella vetrina (per frontend pubblico)
     */
    @Transactional(readOnly = true)
    public List<AutoVetrinaDTO> getAllPubblicate() {
        return vetrinaRepository.findAllPubblicateAmmissibili(RegoleVetrina.dataLimiteVenditeRecenti())
            .stream()
            .map(this::toPublicDto)
            .collect(Collectors.toList());
    }

    /** Riepilogo leggero per il gestionale, senza caricare la galleria. */
    @Transactional(readOnly = true)
    public List<AutoVetrinaRiepilogoDTO> getAllForGestionale() {
        return vetrinaRepository.findAllRiepiloghi();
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

    /** Dettaglio destinato ai visitatori: solo annunci pubblicati e ancora ammissibili. */
    @Transactional(readOnly = true)
    public Optional<AutoVetrinaDTO> getByIdPubblicabile(Long autoId) {
        return vetrinaRepository.findPubblicataAmmissibileByAutoId(
                autoId, RegoleVetrina.dataLimiteVenditeRecenti())
            .map(this::toPublicDto);
    }

    private AutoVetrinaDTO toPublicDto(AutoVetrina entity) {
        AutoVetrinaDTO dto = AutoVetrinaDTO.fromEntity(entity);
        dto.setImmaginePrincipale(storageService.getDisplayPublicUrl(dto.getImmaginePrincipale()));
        if (dto.getImmagini() != null) {
            dto.getImmagini().forEach(immagine ->
                immagine.setUrlImmagine(storageService.getDisplayPublicUrl(immagine.getUrlImmagine())));
        }
        return dto;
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
        verificaAmmissibilitaPubblicazione(auto, Boolean.TRUE.equals(request.getPubblicata()));
        AutoVetrina vetrina = vetrinaRepository.findById(request.getAutoId())
            .orElse(new AutoVetrina());

        vetrina.setAuto(auto);
        vetrina.setDescrizione(request.getDescrizione());
        vetrina.setPrezzoVendita(request.getPrezzoVendita());
        vetrina.setPubblicata(request.getPubblicata());
        if (request.getCategoria() != null) {
            vetrina.setCategoria(request.getCategoria());
        }

        // 3. Upload immagini tramite provider storage configurato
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
     * Salva dati e galleria nella stessa transazione: l'annuncio diventa pubblico
     * solo quando l'intero contenuto è persistito.
     */
    @Transactional
    public void saveVetrinaCompleta(Long autoId, String descrizione, java.math.BigDecimal prezzoVendita,
                                    String immaginePrincipale, Categoria categoria,
                                    List<ImmagineGalleriaRequest> immagini) {
        if (descrizione == null || descrizione.isBlank() || descrizione.length() > 2000) {
            throw new IllegalArgumentException("La descrizione è obbligatoria e non può superare 2000 caratteri");
        }
        if (prezzoVendita == null || prezzoVendita.signum() <= 0) {
            throw new IllegalArgumentException("Il prezzo di vendita deve essere maggiore di zero");
        }
        if (immagini == null || immagini.isEmpty() || immagini.size() > 20) {
            throw new IllegalArgumentException("La galleria deve contenere da 1 a 20 immagini");
        }

        Auto auto = autoRepository.findById(autoId)
            .orElseThrow(() -> new NotFoundException("Auto non trovata"));
        verificaAmmissibilitaPubblicazione(auto, true);
        AutoVetrina vetrina = vetrinaRepository.findByIdWithImmagini(autoId)
            .orElseGet(AutoVetrina::new);

        Set<String> nuoviUrl = new LinkedHashSet<>();
        for (ImmagineGalleriaRequest immagine : immagini) {
            if (immagine == null || !autoId.equals(immagine.getAutoId())
                    || immagine.getUrlImmagine() == null
                    || !storageService.isManagedPublicUrlForAuto(immagine.getUrlImmagine(), autoId)
                    || !nuoviUrl.add(immagine.getUrlImmagine())) {
                throw new IllegalArgumentException("La galleria contiene un'immagine non valida o duplicata");
            }
        }
        if (!nuoviUrl.contains(immaginePrincipale)) {
            throw new IllegalArgumentException("L'immagine principale deve appartenere alla galleria");
        }

        Set<String> urlDaEliminare = new LinkedHashSet<>();
        immagineRepository.findByAutoVetrinaAutoIdOrderByOrdineAsc(autoId)
            .forEach(img -> urlDaEliminare.add(img.getUrlImmagine()));
        if (vetrina.getImmaginePrincipale() != null) {
            urlDaEliminare.add(vetrina.getImmaginePrincipale());
        }
        urlDaEliminare.removeAll(nuoviUrl);

        vetrina.setAuto(auto);
        vetrina.setDescrizione(descrizione.trim());
        vetrina.setPrezzoVendita(prezzoVendita);
        vetrina.setImmaginePrincipale(immaginePrincipale);
        vetrina.setPubblicata(true);
        if (categoria != null) {
            vetrina.setCategoria(categoria);
        }

        immagineRepository.deleteAllByAutoId(autoId);
        vetrina.clearImmagini();
        for (int i = 0; i < immagini.size(); i++) {
            ImmagineGalleriaRequest dto = immagini.get(i);
            AutoVetrinaImmagine immagine = new AutoVetrinaImmagine();
            immagine.setUrlImmagine(dto.getUrlImmagine());
            immagine.setOrdine(i);
            immagine.setNomeFile(dto.getNomeFile());
            immagine.setDimensioneBytes(dto.getDimensioneBytes() != null ? dto.getDimensioneBytes() : 0L);
            vetrina.addImmagine(immagine);
        }

        vetrinaRepository.save(vetrina);
        log.info("Vetrina salvata per auto {} con {} immagini", autoId, immagini.size());
        dopoCommit(() -> {
            for (String url : urlDaEliminare) {
                try {
                    storageService.deleteFile(url);
                } catch (Exception e) {
                    log.warn("Immagine rimossa dalla galleria ma non eliminata dallo storage");
                }
            }
            ripubblicazioneSito.richiediRipubblicazione();
        });
    }

    /**
     * Compatibilità temporanea con le versioni precedenti del frontend.
     * Le nuove versioni devono usare saveVetrinaCompleta per salvare dati e galleria insieme.
     */
    @Deprecated
    @Transactional
    public void saveVetrinaData(Long autoId, String descrizione, java.math.BigDecimal prezzoVendita,
                                String immaginePrincipale, Categoria categoria) {
        Auto auto = autoRepository.findById(autoId)
            .orElseThrow(() -> new NotFoundException("Auto non trovata"));
        verificaAmmissibilitaPubblicazione(auto, true);
        AutoVetrina vetrina = vetrinaRepository.findById(autoId).orElseGet(AutoVetrina::new);
        vetrina.setAuto(auto);
        vetrina.setDescrizione(descrizione);
        vetrina.setPrezzoVendita(prezzoVendita);
        vetrina.setImmaginePrincipale(immaginePrincipale);
        vetrina.setPubblicata(true);
        if (categoria != null) {
            vetrina.setCategoria(categoria);
        }
        vetrinaRepository.save(vetrina);
        dopoCommit(ripubblicazioneSito::richiediRipubblicazione);
    }

    private void verificaAmmissibilitaPubblicazione(Auto auto, boolean pubblicata) {
        if (!pubblicata || auto.getStato() != Auto.StatoAuto.Venduta) {
            return;
        }
        LocalDate dataLimite = RegoleVetrina.dataLimiteVenditeRecenti();
        if (!movimentoRepository.existsVenditaDal(auto.getId(), dataLimite)) {
            throw new IllegalStateException(
                "Un'auto venduta può essere pubblicata solo entro i tre mesi dalla data di vendita");
        }
    }

    /** Esegue operazioni esterne solo dopo il commit del database. */
    private void dopoCommit(Runnable azione) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    azione.run();
                }
            });
        } else {
            azione.run();
        }
    }

    /**
     * ✅ Salva galleria immagini da URL già caricati sul provider storage
     * Usato dal flusso frontend Angular
     */
    @Transactional
    public void saveGalleriaImmaginiFromUrls(Long autoId, List<ImmagineGalleriaRequest> immagini) {
        if (immagini == null || immagini.isEmpty() || immagini.size() > 20) {
            throw new IllegalArgumentException("La galleria deve contenere da 1 a 20 immagini");
        }
        Set<String> nuoviUrl = new LinkedHashSet<>();
        for (ImmagineGalleriaRequest immagine : immagini) {
            if (immagine == null || !autoId.equals(immagine.getAutoId())
                    || !storageService.isManagedPublicUrlForAuto(immagine.getUrlImmagine(), autoId)
                    || !nuoviUrl.add(immagine.getUrlImmagine())) {
                throw new IllegalArgumentException("La galleria contiene un'immagine non valida o duplicata");
            }
        }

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
        // Storage e rebuild solo dopo il commit del database.
        dopoCommit(() -> {
            for (String url : urlRimossi) {
                if (url != null && !url.isBlank() && !url.equals(principale)) {
                    try {
                        storageService.deleteFile(url);
                    } catch (Exception e) {
                        log.warn("Foto rimossa dalla galleria ma non eliminata dallo storage");
                    }
                }
            }
            ripubblicazioneSito.richiediRipubblicazione();
        });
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

    /**
     * Compensa upload non associati ad alcuna vetrina dopo un errore del flusso frontend.
     */
    public void deleteUploadedImages(Long autoId, List<String> urls) throws IOException {
        if (urls == null || urls.isEmpty() || urls.size() > 20) {
            throw new IllegalArgumentException("Elenco immagini temporanee non valido");
        }
        if (!autoRepository.existsById(autoId)) {
            throw new NotFoundException("Auto non trovata");
        }

        Set<String> unici = new LinkedHashSet<>(urls);
        if (unici.size() != urls.size()
                || unici.stream().anyMatch(url -> !storageService.isManagedPublicUrlForAuto(url, autoId))) {
            throw new IllegalArgumentException("Uno o più URL non appartengono alle immagini temporanee dell'auto");
        }

        for (String url : unici) {
            storageService.deleteFile(url);
        }
    }

    /**
     * Upload singola immagine
     */
    public String uploadSingleImage(Long autoId, MultipartFile file, int index) throws IOException {
        Auto auto = autoRepository.findById(autoId)
            .orElseThrow(() -> new NotFoundException("Auto non trovata"));
        String cartella = SlugAuto.auto(autoId, auto.getMarca(), auto.getModello(), auto.getAnnoImmatricolazione());
        return storageService.uploadFile(autoId, cartella, file, index);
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
            throw new RuntimeException("Vetrina non trovata");
        }

        Set<String> urlDaEliminare = new LinkedHashSet<>();
        immagineRepository.findByAutoVetrinaAutoIdOrderByOrdineAsc(autoId)
            .forEach(img -> urlDaEliminare.add(img.getUrlImmagine()));
        vetrinaRepository.findById(autoId)
            .map(AutoVetrina::getImmaginePrincipale)
            .ifPresent(urlDaEliminare::add);

        // Prima si conferma la rimozione dal database; lo storage viene aggiornato dopo il commit.
        vetrinaRepository.deleteByAutoId(autoId);
        log.info("Vetrina rimossa dal database per auto {}", autoId);
        dopoCommit(() -> {
            for (String url : urlDaEliminare) {
                try {
                    storageService.deleteFile(url);
                } catch (Exception e) {
                    log.warn("Vetrina rimossa ma un'immagine non è stata eliminata dallo storage");
                }
            }
            ripubblicazioneSito.richiediRipubblicazione();
        });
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
            .map(AutoVetrina::getImmaginePrincipale)
            .ifPresent(urlImmagini::add);

        // Chiamato anche da AutoService.deleteAuto: non eliminare file prima del commit DB.
        dopoCommit(() -> {
            for (String url : urlImmagini) {
                try {
                    storageService.deleteFile(url);
                } catch (Exception e) {
                    log.warn("Immagine dell'auto {} non eliminata dallo storage", autoId);
                }
            }
        });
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
            .orElseThrow(() -> new RuntimeException("Vetrina non trovata"));
        
        verificaAmmissibilitaPubblicazione(vetrina.getAuto(), pubblicata);
        vetrina.setPubblicata(pubblicata);
        vetrinaRepository.save(vetrina);
        dopoCommit(ripubblicazioneSito::richiediRipubblicazione);
    }
}