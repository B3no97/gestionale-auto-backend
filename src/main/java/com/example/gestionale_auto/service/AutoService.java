// ============================================
// 3. Service - AutoService.java
// ============================================
package com.example.gestionale_auto.service;

import com.example.gestionale_auto.exception.NotFoundException;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AutoService {

    private final AutoRepository autoRepository;
    private final RipubblicazioneSitoService ripubblicazioneSito;

    // CREATE
    @Transactional
    public Auto createAuto(Auto auto) {
        auto.setTarga(auto.getTarga().toUpperCase());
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
        return autoRepository.findByStato(stato);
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
        
        existingAuto.setMarca(auto.getMarca());
        existingAuto.setModello(auto.getModello());
        existingAuto.setTarga(auto.getTarga().toUpperCase());
        existingAuto.setAnnoImmatricolazione(auto.getAnnoImmatricolazione());
        // Prima chilometraggio e colore venivano ignorati: la modifica non veniva salvata
        existingAuto.setChilometraggio(auto.getChilometraggio());
        existingAuto.setColore(auto.getColore());
        existingAuto.setCarburante(auto.getCarburante());
        existingAuto.setCambio(auto.getCambio());
        existingAuto.setPotenzaKw(auto.getPotenzaKw());
        existingAuto.setCilindrataCc(auto.getCilindrataCc());
        existingAuto.setDataAcquisto(auto.getDataAcquisto());
        existingAuto.setStato(auto.getStato());
        //existingAuto.setNote(auto.getNote());

        Auto salvata = autoRepository.save(existingAuto);
        // Lo stato (es. Venduta) cambia cosa mostra il sito: chiede di ripubblicarlo
        ripubblicazioneSito.richiediRipubblicazione();
        return salvata;
    }

    // DELETE
    @Transactional
    public void deleteAuto(Long id) {
        if (!autoRepository.existsById(id)) {
            throw new NotFoundException("Auto non trovata con id: " + id);
        }
        autoRepository.deleteById(id);
        ripubblicazioneSito.richiediRipubblicazione();
    }

    // UTILITY - Count by stato
    @Transactional(readOnly = true)
    public Long countByStato(String stato) {
        return autoRepository.countByStato(stato);
    }


    // UTILITY - Get auto ferme
    @Transactional(readOnly = true)
    public List<Auto> getAutoFerme() {
        LocalDate dataLimite = LocalDate.now().minusDays(90);
        return autoRepository.findAutoFerme(dataLimite);
    }
}