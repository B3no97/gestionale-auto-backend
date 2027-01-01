package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;

/**
 * Assegna progressivi fiscali distinti per acquisti, vendite e margine.
 * Il lock sulla configurazione singleton serializza l'assegnazione concorrente.
 * I numeri non vengono mai cancellati o riutilizzati in caso di annullo/storno.
 */
@Service
@RequiredArgsConstructor
public class ProtocolloIvaService {
    private final ConfigurazioneIvaRepository configurazioni;
    private final RegistrazioneIvaRepository registrazioni;
    private final OperazioneMargineIvaRepository operazioniMargine;

    @Transactional
    public void assegna(RegistrazioneIva registrazione) {
        if (registrazione.getNumeroProtocollo() != null) return;
        LocalDate data = registrazione.getDataRegistrazione();
        if (data == null || registrazione.getDirezione() == null
                || registrazione.getDirezione() == RegistrazioneIva.Direzione.DA_VERIFICARE) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Impossibile assegnare il protocollo senza data e direzione del registro IVA.");
        }
        bloccaContatore();
        String registro = registrazione.getDirezione() == RegistrazioneIva.Direzione.ACQUISTO
            ? "ACQUISTI" : "VENDITE";
        int anno = data.getYear();
        registrazioni.findTopByRegistroProtocolloAndAnnoProtocolloOrderByDataRegistrazioneDescNumeroProtocolloDesc(registro, anno)
            .filter(r -> r.getDataRegistrazione() != null && data.isBefore(r.getDataRegistrazione()))
            .ifPresent(r -> { throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Protocollo " + registro + "/" + anno + " fuori sequenza: la data di registrazione "
                    + data + " precede l'ultima data protocollata " + r.getDataRegistrazione()
                    + ". Completare la sequenza cronologica prima di validare."); });
        long prossimo = registrazioni
            .findTopByRegistroProtocolloAndAnnoProtocolloOrderByNumeroProtocolloDesc(registro, anno)
            .map(r -> r.getNumeroProtocollo() + 1L).orElse(1L);
        registrazione.setRegistroProtocollo(registro);
        registrazione.setAnnoProtocollo(anno);
        registrazione.setNumeroProtocollo(prossimo);
    }

    @Transactional
    public void assegna(OperazioneMargineIva operazione) {
        if (operazione.getNumeroProtocollo() != null) return;
        LocalDate data = operazione.getDataOperazione();
        if (data == null) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Impossibile assegnare il protocollo del margine senza data di registrazione.");
        }
        bloccaContatore();
        int anno = data.getYear();
        long prossimo = operazioniMargine.findTopByAnnoProtocolloOrderByNumeroProtocolloDesc(anno)
            .map(r -> r.getNumeroProtocollo() + 1L).orElse(1L);
        operazione.setAnnoProtocollo(anno);
        operazione.setNumeroProtocollo(prossimo);
    }

    private void bloccaContatore() {
        configurazioni.findByIdForUpdate(1L).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.CONFLICT,
                "Configurazione IVA singleton non disponibile: protocollo non assegnato."));
    }
}
