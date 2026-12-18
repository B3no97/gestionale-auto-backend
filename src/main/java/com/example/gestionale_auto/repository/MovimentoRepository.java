package com.example.gestionale_auto.repository;

import com.example.gestionale_auto.model.Movimento;
import com.example.gestionale_auto.model.TipoMovimento;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MovimentoRepository extends JpaRepository<Movimento, Long> {
    List<Movimento> findByVeicoloId(Long veicoloId);
    List<Movimento> findByVeicoloIdAndTipo(Long veicoloId, TipoMovimento tipo);
}
