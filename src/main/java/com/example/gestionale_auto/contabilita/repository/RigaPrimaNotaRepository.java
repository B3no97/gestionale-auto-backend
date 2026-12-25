package com.example.gestionale_auto.contabilita.repository;

import com.example.gestionale_auto.contabilita.model.RigaPrimaNota;
import com.example.gestionale_auto.contabilita.dto.BilancioVerificaRigaResponse;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface RigaPrimaNotaRepository extends JpaRepository<RigaPrimaNota, Long> {
    @Query("""
        SELECT COALESCE(SUM(r.dare), 0) - COALESCE(SUM(r.avere), 0)
        FROM RigaPrimaNota r
        JOIN r.primaNota p
        WHERE r.conto.id = :contoId
          AND p.stato = com.example.gestionale_auto.contabilita.model.StatoPrimaNota.CONTABILIZZATA
          AND p.dataRegistrazione < :dal
    """)
    java.math.BigDecimal saldoAperturaConto(@Param("contoId") Long contoId, @Param("dal") LocalDate dal);

    @Query("""
        SELECT new com.example.gestionale_auto.contabilita.dto.BilancioVerificaRigaResponse(
            c.id, r.contoCodiceSnapshot, r.contoDescrizioneSnapshot, c.classe,
            COALESCE(SUM(r.dare), 0), COALESCE(SUM(r.avere), 0),
            CASE WHEN COALESCE(SUM(r.dare), 0) > COALESCE(SUM(r.avere), 0)
                 THEN COALESCE(SUM(r.dare), 0) - COALESCE(SUM(r.avere), 0) ELSE 0 END,
            CASE WHEN COALESCE(SUM(r.avere), 0) > COALESCE(SUM(r.dare), 0)
                 THEN COALESCE(SUM(r.avere), 0) - COALESCE(SUM(r.dare), 0) ELSE 0 END
        )
        FROM RigaPrimaNota r
        JOIN r.primaNota p
        JOIN r.conto c
        WHERE p.stato = com.example.gestionale_auto.contabilita.model.StatoPrimaNota.CONTABILIZZATA
          AND p.dataRegistrazione BETWEEN :dal AND :al
        GROUP BY c.id, r.contoCodiceSnapshot, r.contoDescrizioneSnapshot, c.classe
        ORDER BY r.contoCodiceSnapshot
    """)
    List<BilancioVerificaRigaResponse> bilancioVerifica(@Param("dal") LocalDate dal, @Param("al") LocalDate al);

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
