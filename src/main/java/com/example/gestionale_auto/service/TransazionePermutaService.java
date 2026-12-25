/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.example.gestionale_auto.service;

import com.example.gestionale_auto.dto.*;
import com.example.gestionale_auto.exception.NotFoundException;
import com.example.gestionale_auto.model.*;
import com.example.gestionale_auto.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TransazionePermutaService {

    private final TransazionePermutaRepository permutaRepository;
    private final AutoRepository autoRepository;
    private final MovimentoRepository movimentoRepository;
    private final RipubblicazioneSitoService ripubblicazioneSito;

    // ========== GET ALL ==========
    
    public List<TransazionePermutaCompletaResponse> getAllTransazioni() {
        List<Object[]> results = permutaRepository.findAllComplete();
        return results.stream()
            .map(this::mapToCompletaResponse)
            .collect(Collectors.toList());
    }

    // ========== GET BY ID ==========
    
    public TransazionePermutaCompletaResponse getTransazioneById(Long id) {
        Object[] result = permutaRepository.findCompleteById(id)
            .orElseThrow(() -> new NotFoundException("Transazione permuta non trovata con ID: " + id));
        
        return mapToCompletaResponse(result);
    }

    // ========== GET BY AUTO VENDUTA ==========
    
    public TransazionePermutaCompletaResponse getTransazioneByAutoVenduta(Long autoVendutaId) {
        Object[] result = permutaRepository.findCompleteByAutoVendutaId(autoVendutaId)
            .orElseThrow(() -> new NotFoundException("Nessuna transazione trovata per auto venduta ID: " + autoVendutaId));
        
        return mapToCompletaResponse(result);
    }

    // ========== GET BY AUTO RICEVUTA ==========
    
    public TransazionePermutaCompletaResponse getTransazioneByAutoRicevuta(Long autoRicevutaId) {
        Object[] result = permutaRepository.findCompleteByAutoRicevutaId(autoRicevutaId)
            .orElseThrow(() -> new NotFoundException("Nessuna transazione trovata per auto ricevuta ID: " + autoRicevutaId));
        
        return mapToCompletaResponse(result);
    }

    // ========== CHECK IF AUTO IN PERMUTA ==========
    
    public boolean isAutoInPermuta(Long autoId) {
        return permutaRepository.existsByAutoVendutaIdOrAutoRicevutaId(autoId, autoId);
    }

    /**
     * Registra l'intero ciclo di permuta con un solo commit DB.
     * Se una qualsiasi scrittura fallisce, Spring esegue il rollback di tutte.
     */
    @Transactional
    public TransazionePermutaResponse createPermutaCompleta(PermutaCompletaRequest request) {
        // Serializza le permute concorrenti sulla stessa auto ceduta.
        Auto autoVenduta = autoRepository.findByIdForUpdate(request.getAutoVendutaId())
            .orElseThrow(() -> new NotFoundException("Auto ceduta non trovata"));

        if (autoVenduta.getStato() != Auto.StatoAuto.Disponibile) {
            throw new IllegalStateException("L'auto ceduta non è disponibile");
        }
        if (permutaRepository.existsByAutoVendutaIdOrAutoRicevutaId(
                autoVenduta.getId(), autoVenduta.getId())) {
            throw new IllegalStateException("L'auto ceduta è già coinvolta in una permuta");
        }
        boolean venditaEsistente = movimentoRepository.findByVeicoloId(autoVenduta.getId()).stream()
            .anyMatch(m -> com.example.gestionale_auto.economia.CalcoloEconomico.isVendita(
                m.getTipo() == Movimento.TipoMovimento.Costo, m.getCategoria()));
        if (venditaEsistente) {
            throw new IllegalStateException("L'auto ceduta ha già un movimento di vendita");
        }

        AutoPermutaRequest datiRicevuta = request.getAutoRicevuta();
        Auto autoRicevuta = new Auto();
        autoRicevuta.setMarca(datiRicevuta.getMarca().trim());
        autoRicevuta.setModello(datiRicevuta.getModello().trim());
        String targaRicevuta = datiRicevuta.getTarga().replaceAll("[^A-Za-z0-9]", "").toUpperCase(java.util.Locale.ROOT);
        if (targaRicevuta.isBlank() || targaRicevuta.length() > 15) {
            throw new IllegalArgumentException("La targa dell'auto ricevuta in permuta non è valida.");
        }
        if (autoRepository.findByTargaIgnoreCase(targaRicevuta).isPresent()) {
            throw new IllegalArgumentException("Esiste già un veicolo con questa targa.");
        }
        autoRicevuta.setTarga(targaRicevuta);
        String telaioRicevuto = datiRicevuta.getTelaio() == null || datiRicevuta.getTelaio().isBlank()
            ? null : datiRicevuta.getTelaio().replaceAll("[^A-Za-z0-9]", "").toUpperCase(java.util.Locale.ROOT);
        if (telaioRicevuto != null) {
            if (!telaioRicevuto.matches("[A-HJ-NPR-Z0-9]{17}")) {
                throw new IllegalArgumentException("Il numero di telaio dell'auto ricevuta deve contenere 17 caratteri validi.");
            }
            if (autoRepository.findByTelaioIgnoreCase(telaioRicevuto).isPresent()) {
                throw new IllegalArgumentException("Esiste già un veicolo con questo numero di telaio.");
            }
        }
        autoRicevuta.setTelaio(telaioRicevuto);
        autoRicevuta.setAnnoImmatricolazione(datiRicevuta.getAnnoImmatricolazione());
        autoRicevuta.setChilometraggio(datiRicevuta.getChilometraggio());
        autoRicevuta.setPotenzaKw(datiRicevuta.getPotenzaKw());
        autoRicevuta.setCilindrataCc(datiRicevuta.getCilindrataCc());
        autoRicevuta.setCarburante(datiRicevuta.getCarburante());
        autoRicevuta.setCambio(datiRicevuta.getCambio());
        autoRicevuta.setColore(datiRicevuta.getColore());
        autoRicevuta.setDataAcquisto(datiRicevuta.getDataAcquisto());
        autoRicevuta.setDataScadenzaRevisione(datiRicevuta.getDataScadenzaRevisione());
        autoRicevuta.setStato(Auto.StatoAuto.Disponibile);
        Auto ricevutaSalvata = autoRepository.save(autoRicevuta);

        Movimento costoAcquisto = new Movimento(
            ricevutaSalvata.getId(),
            ricevutaSalvata.getTarga(),
            Movimento.TipoMovimento.Costo,
            "Acquisto",
            "Auto ricevuta in permuta per " + autoVenduta.getTarga(),
            request.getDataTransazione(),
            request.getValoreAutoRicevuta()
        );
        movimentoRepository.save(costoAcquisto);

        String descrizione = request.getDescrizione() == null ? "" : request.getDescrizione().trim();
        Movimento movimentoVendita = new Movimento(
            autoVenduta.getId(),
            autoVenduta.getTarga(),
            Movimento.TipoMovimento.Ricavo,
            "Vendita con Permuta",
            descrizione,
            request.getDataTransazione(),
            request.getPrezzoVendita()
        );
        Movimento venditaSalvata = movimentoRepository.save(movimentoVendita);

        autoVenduta.setStato(Auto.StatoAuto.Venduta);
        autoRepository.save(autoVenduta);

        TransazionePermuta transazione = new TransazionePermuta();
        transazione.setAutoVendutaId(autoVenduta.getId());
        transazione.setAutoRicevutaId(ricevutaSalvata.getId());
        transazione.setMovimentoVenditaId(venditaSalvata.getId());
        transazione.setDataTransazione(request.getDataTransazione());
        transazione.setPrezzoVendita(request.getPrezzoVendita());
        TransazionePermuta salvata = permutaRepository.save(transazione);

        ripubblicazioneSito.richiediRipubblicazione();
        return mapToResponse(salvata);
    }

    // ========== CREATE ==========
    
    @Transactional
    public TransazionePermutaResponse createTransazione(TransazionePermutaRequest request) {
        
        // Validazioni
        if (request.getAutoVendutaId().equals(request.getAutoRicevutaId())) {
            throw new IllegalArgumentException("Auto venduta e ricevuta devono essere diverse");
        }

        // Verifica che le auto esistano
        if (!autoRepository.existsById(request.getAutoVendutaId())) {
            throw new NotFoundException("Auto venduta non trovata");
        }
        if (!autoRepository.existsById(request.getAutoRicevutaId())) {
            throw new NotFoundException("Auto ricevuta non trovata");
        }

        Auto autoVenduta = autoRepository.findById(request.getAutoVendutaId())
            .orElseThrow(() -> new NotFoundException("Auto venduta non trovata"));
        Auto autoRicevuta = autoRepository.findById(request.getAutoRicevutaId())
            .orElseThrow(() -> new NotFoundException("Auto ricevuta non trovata"));

        Movimento movimentoVendita = movimentoRepository.findById(request.getMovimentoVenditaId())
            .orElseThrow(() -> new NotFoundException("Movimento vendita non trovato"));

        // La transazione deve riferirsi proprio al ricavo di vendita dell'auto ceduta.
        if (!request.getAutoVendutaId().equals(movimentoVendita.getVeicoloId())
                || movimentoVendita.getTipo() != Movimento.TipoMovimento.Ricavo
                || !com.example.gestionale_auto.economia.CalcoloEconomico.isVendita(
                    false, movimentoVendita.getCategoria())) {
            throw new IllegalArgumentException(
                "Il movimento indicato non è una vendita valida dell'auto ceduta");
        }
        if (movimentoVendita.getImporto() == null
                || movimentoVendita.getImporto().compareTo(request.getPrezzoVendita()) != 0) {
            throw new IllegalArgumentException(
                "Il prezzo della permuta deve coincidere con l'importo del movimento di vendita");
        }
        if (autoVenduta.getStato() != Auto.StatoAuto.Venduta) {
            throw new IllegalStateException("L'auto ceduta deve risultare venduta");
        }
        if (autoRicevuta.getStato() != Auto.StatoAuto.Disponibile) {
            throw new IllegalStateException("L'auto ricevuta deve essere disponibile");
        }

        // Un veicolo può comparire una sola volta nel ciclo di permuta.
        if (permutaRepository.existsByAutoVendutaIdOrAutoRicevutaId(
                request.getAutoVendutaId(), request.getAutoVendutaId())) {
            throw new IllegalStateException("Auto venduta già coinvolta in un'altra permuta");
        }
        if (permutaRepository.existsByAutoVendutaIdOrAutoRicevutaId(
                request.getAutoRicevutaId(), request.getAutoRicevutaId())) {
            throw new IllegalStateException("Auto ricevuta già coinvolta in un'altra permuta");
        }

        // Crea entità
        TransazionePermuta transazione = new TransazionePermuta();
        transazione.setAutoVendutaId(request.getAutoVendutaId());
        transazione.setAutoRicevutaId(request.getAutoRicevutaId());
        transazione.setMovimentoVenditaId(request.getMovimentoVenditaId());
        transazione.setDataTransazione(request.getDataTransazione());
        transazione.setPrezzoVendita(request.getPrezzoVendita());

        // Salva
        TransazionePermuta saved = permutaRepository.save(transazione);

        return mapToResponse(saved);
    }

    // ========== DELETE ==========
    
    @Transactional
    public void deleteTransazione(Long id) {
        
        TransazionePermuta transazione = permutaRepository.findById(id)
            .orElseThrow(() -> new NotFoundException("Transazione non trovata"));

        Long autoVendutaId = transazione.getAutoVendutaId();
        Long autoRicevutaId = transazione.getAutoRicevutaId();
        Long movimentoVenditaId = transazione.getMovimentoVenditaId();

        // 1. Elimina movimento vendita
        movimentoRepository.deleteById(movimentoVenditaId);

        // 2. Ripristina stato auto venduta a "Disponibile"
        Auto autoVenduta = autoRepository.findById(autoVendutaId)
            .orElseThrow(() -> new NotFoundException("Auto venduta non trovata"));
        autoVenduta.setStato(Auto.StatoAuto.Disponibile);
        autoRepository.save(autoVenduta);

        // 3. Elimina auto ricevuta (CASCADE elimina anche i suoi movimenti e la transazione)
        autoRepository.deleteById(autoRicevutaId);
        ripubblicazioneSito.richiediRipubblicazione();
        
        // Note: la transazione viene eliminata automaticamente grazie al CASCADE
    }

    // ========== MAPPER METHODS ==========
    
    private TransazionePermutaResponse mapToResponse(TransazionePermuta entity) {
        TransazionePermutaResponse response = new TransazionePermutaResponse();
        response.setId(entity.getId());
        response.setAutoVendutaId(entity.getAutoVendutaId());
        response.setAutoRicevutaId(entity.getAutoRicevutaId());
        response.setMovimentoVenditaId(entity.getMovimentoVenditaId());
        response.setDataTransazione(entity.getDataTransazione());
        response.setPrezzoVendita(entity.getPrezzoVendita());
        response.setCreatedAt(entity.getCreatedAt());
        response.setUpdatedAt(entity.getUpdatedAt());
        return response;
    }

    private TransazionePermutaCompletaResponse mapToCompletaResponse(Object[] row) {
        TransazionePermutaCompletaResponse response = new TransazionePermutaCompletaResponse();
        
        int i = 0;
        response.setId(((Number) row[i++]).longValue());
        response.setDataTransazione(((java.sql.Date) row[i++]).toLocalDate());
        response.setPrezzoVendita((BigDecimal) row[i++]);
        response.setMovimentoVenditaId(((Number) row[i++]).longValue());
        
        // Auto venduta
        response.setAutoVendutaId(((Number) row[i++]).longValue());
        response.setAutoVendutaMarca((String) row[i++]);
        response.setAutoVendutaModello((String) row[i++]);
        response.setAutoVendutaTarga((String) row[i++]);
        response.setAutoVendutaStato((String) row[i++]);
        response.setAutoVendutaAnno((Integer) row[i++]);
        
        // Auto ricevuta
        response.setAutoRicevutaId(((Number) row[i++]).longValue());
        response.setAutoRicevutaMarca((String) row[i++]);
        response.setAutoRicevutaModello((String) row[i++]);
        response.setAutoRicevutaTarga((String) row[i++]);
        response.setAutoRicevutaStato((String) row[i++]);
        response.setAutoRicevutaAnno((Integer) row[i++]);
        
        // Timestamp
        response.setCreatedAt(((Timestamp) row[i++]).toLocalDateTime());
        response.setUpdatedAt(((Timestamp) row[i++]).toLocalDateTime());
        
        return response;
    }
}