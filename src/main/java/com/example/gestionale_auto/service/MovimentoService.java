package com.example.gestionale_auto.service;

import com.example.gestionale_auto.model.Movimento;
import com.example.gestionale_auto.model.TipoMovimento;
import com.example.gestionale_auto.repository.MovimentoRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.math.BigDecimal;

@Service
public class MovimentoService {

    @Autowired
    private MovimentoRepository movimentoRepository;

    public List<Movimento> getAllMovimenti() {
        return movimentoRepository.findAll();
    }

    public Optional<Movimento> getMovimentoById(Long id) {
        return movimentoRepository.findById(id);
    }

    public List<Movimento> getMovimentiByVeicoloId(Long veicoloId) {
        return movimentoRepository.findByVeicoloId(veicoloId);
    }

    public Movimento saveMovimento(Movimento movimento) {
        return movimentoRepository.save(movimento);
    }

    public void deleteMovimento(Long id) {
        movimentoRepository.deleteById(id);
    }



    public BigDecimal getTotaleCostiByVeicoloId(Long veicoloId) {
        return movimentoRepository.findByVeicoloIdAndTipo(veicoloId, TipoMovimento.COSTO)
                .stream()
                .map(Movimento::getImporto)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal getTotaleRicaviByVeicoloId(Long veicoloId) {
        return movimentoRepository.findByVeicoloIdAndTipo(veicoloId, TipoMovimento.RICAVO)
                .stream()
                .map(Movimento::getImporto)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

}
