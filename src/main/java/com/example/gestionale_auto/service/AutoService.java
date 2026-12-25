// ============================================
// 3. Service - AutoService.java
// ============================================
package com.example.gestionale_auto.service;

import com.example.gestionale_auto.economia.CalcoloEconomico;
import com.example.gestionale_auto.model.Movimento;
import com.example.gestionale_auto.repository.MovimentoRepository;
import com.example.gestionale_auto.exception.NotFoundException;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class AutoService {

    private final AutoRepository autoRepository;
    private final MovimentoRepository movimentoRepository;
    private final RipubblicazioneSitoService ripubblicazioneSito;
    private final AutoVetrinaService vetrinaService;

    // CREATE
    @Transactional
    public Auto createAuto(Auto auto) {
        // Un id inviato dal client trasformerebbe l'inserimento in una sovrascrittura di un'auto esistente
        auto.setId(null);
        auto.setTarga(normalizzaTarga(auto.getTarga()));
        auto.setTelaio(normalizzaTelaio(auto.getTelaio()));
        if (autoRepository.existsByTarga(auto.getTarga())) {
            throw new IllegalArgumentException("Esiste già un veicolo con questa targa.");
        }
        if (auto.getTelaio() != null && autoRepository.existsByTelaioIgnoreCase(auto.getTelaio())) {
            throw new IllegalArgumentException("Esiste già un veicolo con questo numero di telaio.");
        }
        return autoRepository.save(auto);
    }

    // READ - Get all
    @Transactional(readOnly = true)
    public List<Auto> getAllAuto() {
        return autoRepository.findAll();
    }

    // READ - Get by ID
    @Transactional(readOnly = true)
    public Auto getAutoById(Long id) {
        return autoRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Auto non trovata con id: " + id));
    }

    // READ - Get by targa
    @Transactional(readOnly = true)
    public Auto getAutoByTarga(String targa) {
        return autoRepository.findByTarga(targa.toUpperCase())
                .orElseThrow(() -> new NotFoundException("Auto non trovata con targa: " + targa));
    }

    // READ - Get by stato
    @Transactional(readOnly = true)
    public List<Auto> getAutoByStato(String stato) {
        return autoRepository.findByStato(parseStato(stato));
    }

    // READ - Get by date range
    @Transactional(readOnly = true)
    public List<Auto> getAutoByDateRange(LocalDate start, LocalDate end) {
        return autoRepository.findByDataAcquistoBetween(start, end);
    }

    // UPDATE
    @Transactional
    public Auto updateAuto(Long id, Auto auto) {
        Auto existingAuto = getAutoById(id);
        if (existingAuto.getStato() == Auto.StatoAuto.Venduta && auto.getStato() == Auto.StatoAuto.Disponibile
                && movimentoRepository.findByVeicoloId(id).stream().anyMatch(m -> CalcoloEconomico.isVendita(
                        m.getTipo() == Movimento.TipoMovimento.Costo, m.getCategoria()))) {
            throw new IllegalArgumentException("Elimina prima il movimento di vendita per riportare il veicolo Disponibile");
        }
        
        existingAuto.setMarca(auto.getMarca());
        existingAuto.setModello(auto.getModello());
        String nuovaTarga = normalizzaTarga(auto.getTarga());
        // I client meno recenti non inviano il campo telaio: in tal caso si conserva quello già registrato.
        String nuovoTelaio = auto.getTelaio() == null || auto.getTelaio().isBlank()
            ? existingAuto.getTelaio() : normalizzaTelaio(auto.getTelaio());
        autoRepository.findByTargaIgnoreCase(nuovaTarga)
            .filter(trovata -> !trovata.getId().equals(id))
            .ifPresent(trovata -> { throw new IllegalArgumentException("Esiste già un veicolo con questa targa."); });
        if (nuovoTelaio != null) {
            autoRepository.findByTelaioIgnoreCase(nuovoTelaio)
                .filter(trovata -> !trovata.getId().equals(id))
                .ifPresent(trovata -> { throw new IllegalArgumentException("Esiste già un veicolo con questo numero di telaio."); });
        }
        existingAuto.setTarga(nuovaTarga);
        existingAuto.setTelaio(nuovoTelaio);
        existingAuto.setAnnoImmatricolazione(auto.getAnnoImmatricolazione());
        // Prima chilometraggio e colore venivano ignorati: la modifica non veniva salvata
        existingAuto.setChilometraggio(auto.getChilometraggio());
        existingAuto.setColore(auto.getColore());
        existingAuto.setCarburante(auto.getCarburante());
        existingAuto.setCambio(auto.getCambio());
        existingAuto.setPotenzaKw(auto.getPotenzaKw());
        existingAuto.setCilindrataCc(auto.getCilindrataCc());
        existingAuto.setDataAcquisto(auto.getDataAcquisto());
        existingAuto.setDataScadenzaRevisione(auto.getDataScadenzaRevisione());
        existingAuto.setStato(auto.getStato());
        //existingAuto.setNote(auto.getNote());

        Auto salvata = autoRepository.save(existingAuto);
        // Lo stato (es. Venduta) cambia cosa mostra il sito: chiede di ripubblicarlo
        ripubblicazioneSito.richiediRipubblicazione();
        return salvata;
    }

    private String normalizzaTarga(String valore) {
        if (valore == null || valore.isBlank()) {
            throw new IllegalArgumentException("La targa è obbligatoria.");
        }
        return valore.replaceAll("[^A-Za-z0-9]", "").toUpperCase(java.util.Locale.ROOT);
    }

    private String normalizzaTelaio(String valore) {
        if (valore == null || valore.isBlank()) return null;
        String normalizzato = valore.replaceAll("[^A-Za-z0-9]", "").toUpperCase(java.util.Locale.ROOT);
        if (!normalizzato.matches("[A-HJ-NPR-Z0-9]{17}")) {
            throw new IllegalArgumentException("Il numero di telaio deve contenere 17 caratteri alfanumerici validi (senza I, O e Q).");
        }
        return normalizzato;
    }

    // DELETE
    @Transactional
    public void deleteAuto(Long id) {
        if (!autoRepository.existsById(id)) {
            throw new NotFoundException("Auto non trovata con id: " + id);
        }
        // Prima le foto dello storage (si ricavano dagli URL nel database), poi i dati
        try {
            vetrinaService.eliminaFotoDallaStorage(id);
        } catch (java.io.IOException e) {
            log.warn("Foto dell'auto {} non eliminate dallo storage", id, e);
        }
        autoRepository.deleteById(id);
        ripubblicazioneSito.richiediRipubblicazione();
    }

    // UTILITY - Count by stato
    @Transactional(readOnly = true)
    public Long countByStato(String stato) {
        return autoRepository.countByStato(parseStato(stato));
    }


    // Lo stato dell'auto è un enum: il valore ricevuto come testo va convertito (400 se non valido)
    private Auto.StatoAuto parseStato(String stato) {
        for (Auto.StatoAuto s : Auto.StatoAuto.values()) {
            if (s.name().equalsIgnoreCase(stato)) {
                return s;
            }
        }
        throw new IllegalArgumentException("Stato non valido: " + stato + " (valori ammessi: Disponibile, Venduta)");
    }

    // UTILITY - Get auto ferme
    @Transactional(readOnly = true)
    public List<Auto> getAutoFerme() {
        LocalDate dataLimite = LocalDate.now().minusDays(90);
        return autoRepository.findAutoFerme(dataLimite);
    }
}
