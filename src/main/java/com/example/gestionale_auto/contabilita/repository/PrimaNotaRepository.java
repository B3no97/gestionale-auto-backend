package com.example.gestionale_auto.contabilita.repository;

import com.example.gestionale_auto.contabilita.model.PrimaNota;
import com.example.gestionale_auto.contabilita.model.StatoPrimaNota;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.time.LocalDate;

public interface PrimaNotaRepository extends JpaRepository<PrimaNota, Long> {
    @EntityGraph(attributePaths = {"documento", "righe", "righe.conto"})
    Optional<PrimaNota> findWithDetailsById(Long id);

    @EntityGraph(attributePaths = {"documento", "righe", "righe.conto"})
    List<PrimaNota> findAllByOrderByDataRegistrazioneDescIdDesc();

    Optional<PrimaNota> findByChiaveIdempotenza(String chiaveIdempotenza);
    boolean existsByRighe_Conto_Id(Long contoId);
    long countByDataRegistrazioneBetweenAndStato(LocalDate dal, LocalDate al, StatoPrimaNota stato);
}
