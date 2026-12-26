package com.example.gestionale_auto.contabilita.service;

import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.repository.AnagraficaAmministrativaRepository;
import com.example.gestionale_auto.contabilita.dto.*;
import com.example.gestionale_auto.contabilita.model.*;
import com.example.gestionale_auto.contabilita.repository.CausaleContabileRepository;
import com.example.gestionale_auto.contabilita.repository.ContoContabileRepository;
import com.example.gestionale_auto.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class CausaleContabileService {
    private final CausaleContabileRepository causali;
    private final ContoContabileRepository conti;
    private final AnagraficaAmministrativaRepository anagrafiche;

    @Transactional(readOnly = true)
    public List<CausaleContabileResponse> elenco() {
        return causali.findAllByOrderByCodiceAsc().stream().map(this::risposta).toList();
    }

    @Transactional(readOnly = true)
    public CausaleContabileResponse dettaglio(Long id) {
        return causali.findById(id).map(this::risposta)
            .orElseThrow(() -> new NotFoundException("Causale contabile non trovata: " + id));
    }

    @Transactional
    public CausaleContabileResponse crea(CausaleContabileRequest request) {
        String codice = request.codice().trim();
        if (causali.findByCodiceIgnoreCase(codice).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Esiste già una causale contabile con questo codice.");
        }
        CausaleContabile causale = new CausaleContabile();
        causale.setCodice(codice);
        causale.setDescrizione(request.descrizione().trim());
        causale.setTipoDocumento(request.tipoDocumento());
        causale.setAnagrafica(risolviAnagrafica(request.anagraficaId()));
        boolean autocontabilizza = Boolean.TRUE.equals(request.autocontabilizza());
        verificaAutocontabilizzazione(autocontabilizza, causale.getAnagrafica());
        causale.setAutocontabilizza(autocontabilizza);
        causale.setAttiva(request.attiva());
        causale.setVersione(1);
        causale.sostituisciRighe(mappaRighe(request.righe()));
        return risposta(causali.save(causale));
    }

    @Transactional
    public CausaleContabileResponse aggiorna(Long id, CausaleContabileRequest request) {
        CausaleContabile causale = causali.findById(id)
            .orElseThrow(() -> new NotFoundException("Causale contabile non trovata: " + id));
        String codice = request.codice().trim();
        causali.findByCodiceIgnoreCase(codice)
            .filter(esistente -> !esistente.getId().equals(id))
            .ifPresent(esistente -> {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Esiste già una causale contabile con questo codice.");
            });

        causale.setCodice(codice);
        causale.setDescrizione(request.descrizione().trim());
        causale.setTipoDocumento(request.tipoDocumento());
        causale.setAnagrafica(risolviAnagrafica(request.anagraficaId()));
        boolean autocontabilizza = request.autocontabilizza() == null
            ? causale.isAutocontabilizza() : request.autocontabilizza();
        verificaAutocontabilizzazione(autocontabilizza, causale.getAnagrafica());
        causale.setAutocontabilizza(autocontabilizza);
        causale.setAttiva(request.attiva());
        causale.setVersione(causale.getVersione() + 1);
        causale.sostituisciRighe(mappaRighe(request.righe()));
        return risposta(causali.save(causale));
    }

    private void verificaAutocontabilizzazione(boolean abilitata, AnagraficaAmministrativa anagrafica) {
        if (abilitata && anagrafica == null) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "L'autocontabilizzazione può essere abilitata soltanto su una causale associata a una controparte specifica. Le causali generiche producono sempre bozze da verificare.");
        }
    }

    private AnagraficaAmministrativa risolviAnagrafica(Long anagraficaId) {
        if (anagraficaId == null) return null;
        return anagrafiche.findById(anagraficaId)
            .orElseThrow(() -> new NotFoundException("Anagrafica amministrativa non trovata: " + anagraficaId));
    }

    private List<RigaCausaleContabile> mappaRighe(List<RigaCausaleContabileRequest> richieste) {
        if (richieste == null || richieste.size() < 2) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Una causale deve contenere almeno due righe contabili.");
        }
        Set<Integer> numeri = new HashSet<>();
        return richieste.stream().map(request -> {
            if (request.numeroRiga() == null || request.numeroRiga() <= 0 || !numeri.add(request.numeroRiga())) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "La numerazione delle righe della causale deve essere positiva e univoca.");
            }
            ContoContabile conto = conti.findById(request.contoId())
                .orElseThrow(() -> new NotFoundException("Conto contabile non trovato: " + request.contoId()));
            if (!conto.isAttivo() || !conto.isMovimentabile()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Le causali possono utilizzare soltanto conti attivi e movimentabili.");
            }
            if (conto.getTipoPartitario() != TipoPartitarioConto.NESSUNO && !request.associaAnagraficaDocumento()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "La riga utilizza un conto clienti/fornitori: deve associare l'anagrafica del documento.");
            }
            if (conto.getTipoPartitario() == TipoPartitarioConto.NESSUNO && request.associaAnagraficaDocumento()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "È possibile associare automaticamente l'anagrafica soltanto a un conto configurato per il partitario.");
            }
            RigaCausaleContabile riga = new RigaCausaleContabile();
            riga.setNumeroRiga(request.numeroRiga());
            riga.setConto(conto);
            riga.setFonteImporto(request.fonteImporto());
            riga.setVerso(request.verso());
            riga.setDescrizione(request.descrizione().trim());
            riga.setAssociaAnagraficaDocumento(request.associaAnagraficaDocumento());
            return riga;
        }).toList();
    }

    private CausaleContabileResponse risposta(CausaleContabile causale) {
        List<RigaCausaleContabileResponse> righe = causale.getRighe().stream()
            .map(r -> new RigaCausaleContabileResponse(
                r.getId(), r.getNumeroRiga(), r.getConto().getId(), r.getConto().getCodice(),
                r.getConto().getDescrizione(), r.getFonteImporto(), r.getVerso(),
                r.getDescrizione(), r.isAssociaAnagraficaDocumento()))
            .toList();
        AnagraficaAmministrativa anagrafica = causale.getAnagrafica();
        return new CausaleContabileResponse(causale.getId(), causale.getCodice(),
            causale.getDescrizione(), causale.getTipoDocumento(),
            anagrafica == null ? null : anagrafica.getId(),
            anagrafica == null ? null : anagrafica.getDenominazione(),
            causale.isAttiva(), causale.getVersione(), causale.getCreataIl(),
            causale.getModificataIl(), righe, causale.isAutocontabilizza());
    }
}
