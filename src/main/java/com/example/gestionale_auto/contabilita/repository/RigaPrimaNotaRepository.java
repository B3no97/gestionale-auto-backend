package com.example.gestionale_auto.contabilita.repository;

import com.example.gestionale_auto.contabilita.model.RigaPrimaNota;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface RigaPrimaNotaRepository extends JpaRepository<RigaPrimaNota, Long> {
    @Query("""
        SELECT r
        FROM RigaPrimaNota r
        JOIN FETCH r.primaNota p
        LEFT JOIN FETCH p.documento
        WHERE r.conto.id = :contoId
          AND p.stato = com.example.gestionale_auto.contabilita.model.StatoPrimaNota.CONTABILIZZATA
          AND p.dataRegistrazione BETWEEN :dal AND :al
        ORDER BY p.dataRegistrazione, p.id, r.numeroRiga
    """)
    List<RigaPrimaNota> findMovimentiConto(@Param("contoId") Long contoId,
                                           @Param("dal") LocalDate dal,
                                           @Param("al") LocalDate al);
}
