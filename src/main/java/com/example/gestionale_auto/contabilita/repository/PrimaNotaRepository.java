package com.example.gestionale_auto.contabilita.repository;

import com.example.gestionale_auto.contabilita.model.PrimaNota;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PrimaNotaRepository extends JpaRepository<PrimaNota, Long> {
    @EntityGraph(attributePaths = {"documento", "righe", "righe.conto"})
    Optional<PrimaNota> findWithDetailsById(Long id);

    @EntityGraph(attributePaths = {"documento", "righe", "righe.conto"})
    @EntityGraph(attributePaths = {"documento", "righe", "righe.conto"})
    List<PrimaNota> findAllByOrderByDataRegistrazioneDescIdDesc();

    Optional<PrimaNota> findByChiaveIdempotenza(String chiaveIdempotenza);
    boolean existsByRighe_Conto_Id(Long contoId);
}
