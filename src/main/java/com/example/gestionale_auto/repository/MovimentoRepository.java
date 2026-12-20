package com.example.gestionale_auto.repository;

import com.example.gestionale_auto.model.Movimento;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MovimentoRepository extends JpaRepository<Movimento, Long> {
    List<Movimento> findByVeicoloId(Long veicoloId);
    List<Movimento> findByVeicoloIdAndTipo(Long veicoloId, Movimento.TipoMovimento tipo);
}
