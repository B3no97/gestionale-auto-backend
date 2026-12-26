package com.example.gestionale_auto.service;

import com.example.gestionale_auto.economia.CalcoloEconomico;
import com.example.gestionale_auto.model.Auto;
import org.springframework.transaction.annotation.Transactional;
import com.example.gestionale_auto.exception.NotFoundException;
import com.example.gestionale_auto.model.Movimento;
import com.example.gestionale_auto.repository.AutoRepository;
import com.example.gestionale_auto.repository.MovimentoRepository;
import com.example.gestionale_auto.repository.TransazionePermutaRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.math.BigDecimal;

@Service
public class MovimentoService {

    @Autowired
    private MovimentoRepository movimentoRepository;

    @Autowired
    private AutoRepository autoRepository;

    @Autowired
    private TransazionePermutaRepository permutaRepository;

    @Autowired
    private RipubblicazioneSitoService ripubblicazioneSito;

    public List<Movimento> getAllMovimenti() {
        return movimentoRepository.findAll();
    }

    public Optional<Movimento> getMovimentoById(Long id) {
        return movimentoRepository.findById(id);
    }

    public List<Movimento> getMovimentiByVeicoloId(Long veicoloId) {
        return movimentoRepository.findByVeicoloId(veicoloId);
    }

    @Transactional
    public Movimento saveMovimento(Movimento movimento) {
        if (!autoRepository.existsById(movimento.getVeicoloId())) {
            throw new NotFoundException("Auto non trovata con id: " + movimento.getVeicoloId());
        }
        if (movimento.getImporto() == null || movimento.getImporto().signum() < 0) {
            throw new IllegalArgumentException("L'importo non può essere negativo");
        }
        if (isVendita(movimento) && movimentoRepository.findByVeicoloId(movimento.getVeicoloId()).stream()
                .anyMatch(m -> isVendita(m) && !m.getId().equals(movimento.getId()))) {
            throw new IllegalArgumentException("Il veicolo ha già un movimento di vendita");
        }
        boolean eraVendita = false;
        Long veicoloPrecedente = null;
        if (movimento.getId() != null) {
            Movimento precedente = movimentoRepository.findById(movimento.getId()).orElse(null);
            if (precedente != null && isVendita(precedente)) {
                eraVendita = true;
                veicoloPrecedente = precedente.getVeicoloId();
            }
        }
        Movimento salvato = movimentoRepository.save(movimento);
        // Lo stato del veicolo segue i movimenti di vendita, nella stessa transazione
        if (eraVendita && (!isVendita(salvato) || !veicoloPrecedente.equals(salvato.getVeicoloId()))) {
            aggiornaStato(veicoloPrecedente, Auto.StatoAuto.Disponibile);
        }
        if (isVendita(salvato)) {
            aggiornaStato(salvato.getVeicoloId(), Auto.StatoAuto.Venduta);
        }
        return salvato;
    }

    @Transactional
    public void deleteMovimento(Long id) {
        if (permutaRepository.existsByMovimentoVenditaId(id)) {
            throw new IllegalStateException(
                "Il movimento è collegato a una permuta: utilizzare la procedura di annullamento dedicata");
        }
        Movimento movimento = movimentoRepository.findById(id).orElse(null);
        movimentoRepository.deleteById(id);
        if (movimento != null && isVendita(movimento)
                && movimentoRepository.findByVeicoloId(movimento.getVeicoloId()).stream()
                        .noneMatch(m -> !m.getId().equals(id) && isVendita(m))) {
            aggiornaStato(movimento.getVeicoloId(), Auto.StatoAuto.Disponibile);
        }
    }

    private static boolean isVendita(Movimento m) {
        return CalcoloEconomico.isVendita(m.getTipo() == Movimento.TipoMovimento.Costo, m.getCategoria());
    }

    private void aggiornaStato(Long veicoloId, Auto.StatoAuto stato) {
        autoRepository.findById(veicoloId).filter(a -> a.getStato() != stato).ifPresent(a -> {
            a.setStato(stato);
            autoRepository.save(a);
            ripubblicazioneSito.richiediRipubblicazione();
        });
    }



    public BigDecimal getTotaleCostiByVeicoloId(Long veicoloId) {
        return movimentoRepository.findByVeicoloIdAndTipo(veicoloId, Movimento.TipoMovimento.Costo)
                .stream()
                .map(Movimento::getImporto)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal getTotaleRicaviByVeicoloId(Long veicoloId) {
        return movimentoRepository.findByVeicoloIdAndTipo(veicoloId, Movimento.TipoMovimento.Ricavo)
                .stream()
                .map(Movimento::getImporto)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

}
