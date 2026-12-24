package com.example.gestionale_auto.economia;

import com.example.gestionale_auto.economia.Modello.*;
import com.example.gestionale_auto.exception.NotFoundException;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.model.Movimento;
import com.example.gestionale_auto.model.TransazionePermuta;
import com.example.gestionale_auto.repository.AutoRepository;
import com.example.gestionale_auto.repository.AutoVetrinaRepository;
import com.example.gestionale_auto.repository.MovimentoRepository;
import com.example.gestionale_auto.repository.TransazionePermutaRepository;
import com.example.gestionale_auto.service.MovimentoService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

@Service
@RequiredArgsConstructor
public class EconomiaService {
    private static final ZoneId FUSO = ZoneId.of("Europe/Rome");

    private final AutoRepository autoRepository;
    private final MovimentoRepository movimentoRepository;
    private final AutoVetrinaRepository vetrinaRepository;
    private final TransazionePermutaRepository permutaRepository;
    private final MovimentoService movimentoService;

    @Transactional(readOnly = true)
    public Riepilogo riepilogo() {
        return CalcoloEconomico.calcola(
                autoRepository.findAll().stream().map(a -> new Veicolo(a.getId(), a.getTarga(), a.getMarca(),
                        a.getModello(), a.getStato().name(), a.getDataAcquisto())).toList(),
                voci(movimentoRepository.findAll()),
                vetrinaRepository.findAll().stream().map(v -> new Annuncio(v.getAutoId(), v.getPrezzoVendita(),
                        Boolean.TRUE.equals(v.getPubblicata()))).toList(),
                LocalDate.now(FUSO));
    }

    @Transactional(readOnly = true)
    public Simulazione simula(SimulazioneRequest r) {
        List<Voce> voci = r.veicoloId() == null
                ? List.of() : voci(movimentoRepository.findByVeicoloId(r.veicoloId()));
        return CalcoloEconomico.simula(voci, r.prezzoAcquisto(), r.spese(), r.prezzoVendita());
    }

    @Transactional(readOnly = true)
    public Combinato permuta(Long id) {
        TransazionePermuta t = permutaRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Transazione permuta non trovata con ID: " + id));
        List<VeicoloEconomia> veicoli = riepilogo().veicoli();
        return CalcoloEconomico.combina(trova(veicoli, t.getAutoVendutaId()), trova(veicoli, t.getAutoRicevutaId()));
    }

    /** Registra costi mancanti, ricavo e stato in un'unica transazione. */
    @Transactional
    public void vendi(Long veicoloId, VenditaRequest r) {
        Auto auto = autoRepository.findById(veicoloId)
                .orElseThrow(() -> new NotFoundException("Auto non trovata con id: " + veicoloId));
        if (r.prezzoVendita() == null || r.prezzoVendita().signum() <= 0)
            throw new IllegalArgumentException("Il prezzo di vendita deve essere maggiore di zero");
        LocalDate data = r.dataVendita();
        if (data == null || data.isAfter(LocalDate.now(FUSO)) || data.isBefore(auto.getDataAcquisto()))
            throw new IllegalArgumentException("Data di vendita non valida");

        boolean registrato = movimentoRepository.findByVeicoloId(veicoloId).stream()
                .anyMatch(m -> CalcoloEconomico.isAcquisto(m.getTipo() == Movimento.TipoMovimento.Costo, m.getCategoria()));
        if (!registrato) {
            if (r.prezzoAcquisto() == null || r.prezzoAcquisto().signum() <= 0)
                throw new IllegalArgumentException("Il prezzo di acquisto deve essere maggiore di zero");
            salva(auto, Movimento.TipoMovimento.Costo, "Acquisto", "Costo di acquisto del veicolo",
                    auto.getDataAcquisto(), r.prezzoAcquisto());
        }
        if (r.spese() != null && r.spese().signum() != 0) {
            String descrizione = r.descrizioneSpese() == null || r.descrizioneSpese().isBlank()
                    ? "Spese varie (riparazioni, bolli, ecc.)" : r.descrizioneSpese();
            salva(auto, Movimento.TipoMovimento.Costo, "Spese Varie", descrizione, data, r.spese());
        }
        salva(auto, Movimento.TipoMovimento.Ricavo, "Vendita", "Vendita al cliente finale", data, r.prezzoVendita());
    }

    private void salva(Auto auto, Movimento.TipoMovimento tipo, String categoria, String descrizione,
                       LocalDate data, BigDecimal importo) {
        movimentoService.saveMovimento(new Movimento(auto.getId(), auto.getTarga(), tipo, categoria,
                descrizione, data, importo));
    }

    private static List<Voce> voci(List<Movimento> movimenti) {
        return movimenti.stream().map(m -> new Voce(m.getId(), m.getVeicoloId(),
                m.getTipo() == Movimento.TipoMovimento.Costo, m.getCategoria(), m.getData(), m.getImporto())).toList();
    }

    private static VeicoloEconomia trova(List<VeicoloEconomia> veicoli, Long id) {
        return veicoli.stream().filter(v -> v.veicoloId().equals(id)).findFirst()
                .orElseThrow(() -> new NotFoundException("Auto non trovata con id: " + id));
    }
}
