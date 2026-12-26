package com.example.gestionale_auto.repository;

import com.example.gestionale_auto.model.Movimento;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MovimentoRepository extends JpaRepository<Movimento, Long> {
    List<Movimento> findByVeicoloId(Long veicoloId);
    List<Movimento> findByVeicoloIdAndTipo(Long veicoloId, Movimento.TipoMovimento tipo);

    @Query("""
        SELECT CASE WHEN COUNT(m) > 0 THEN true ELSE false END
        FROM Movimento m
        WHERE m.veicoloId = :veicoloId
          AND m.tipo = com.example.gestionale_auto.model.Movimento.TipoMovimento.Ricavo
          AND LOWER(TRIM(m.categoria)) IN ('vendita', 'vendita con permuta')
          AND m.data >= :dataLimite
    """)
    boolean existsVenditaDal(@Param("veicoloId") Long veicoloId, @Param("dataLimite") LocalDate dataLimite);
}
