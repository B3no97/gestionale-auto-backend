package com.example.gestionale_auto.service;

import com.example.gestionale_auto.model.AutoVetrina;
import com.example.gestionale_auto.repository.AutoVetrinaRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

/**
 * Disattiva gli annunci venduti che hanno superato la finestra di tre mesi.
 * Il filtro pubblico resta comunque applicato in lettura: lo scheduler aggiorna
 * lo stato persistito e richiede il rebuild delle pagine statiche.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ScadenzaVetrinaScheduler {

    private final AutoVetrinaRepository vetrinaRepository;
    private final RipubblicazioneSitoService ripubblicazioneSito;

    /** Esegue una prima bonifica dopo l'avvio e poi ripete il controllo ogni 24 ore. */
    @Scheduled(initialDelay = 15_000, fixedDelay = 86_400_000)
    @Transactional
    public void disattivaAnnunciScaduti() {
        List<Long> autoIds = vetrinaRepository.findIdsPubblicatiVendutiNonAmmissibili(
            RegoleVetrina.dataLimiteVenditeRecenti());

        if (autoIds.isEmpty()) {
            log.debug("Nessun annuncio venduto da disattivare");
            return;
        }

        List<AutoVetrina> vetrine = vetrinaRepository.findAllById(autoIds);
        vetrine.forEach(vetrina -> vetrina.setPubblicata(false));
        vetrinaRepository.saveAll(vetrine);

        log.info("Disattivati {} annunci venduti oltre la finestra dei tre mesi", vetrine.size());
        dopoCommit(ripubblicazioneSito::richiediRipubblicazione);
    }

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
}
