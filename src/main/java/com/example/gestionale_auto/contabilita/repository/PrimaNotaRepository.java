package com.example.gestionale_auto.contabilita.repository;

import com.example.gestionale_auto.contabilita.model.PrimaNota;
import com.example.gestionale_auto.contabilita.model.StatoPrimaNota;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.time.LocalDate;

public interface PrimaNotaRepository extends JpaRepository<PrimaNota, Long> {
    @EntityGraph(attributePaths = {"documento", "righe", "righe.conto", "stornoDi", "storno"})
    Optional<PrimaNota> findWithDetailsById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PrimaNota p WHERE p.id = :id")
    Optional<PrimaNota> findWithDetailsByIdForUpdate(@Param("id") Long id);

    @EntityGraph(attributePaths = {"documento", "righe", "righe.conto", "stornoDi"})
    Optional<PrimaNota> findByStornoDiId(Long stornoDiId);

    @EntityGraph(attributePaths = {"documento", "righe", "righe.conto", "righe.anagrafica", "stornoDi", "storno"})
    List<PrimaNota> findAllByOrderByDataRegistrazioneDescIdDesc();

    @EntityGraph(attributePaths = {"documento", "righe", "righe.conto", "righe.anagrafica", "stornoDi", "storno"})
    List<PrimaNota> findAllByDocumentoIdIn(Collection<Long> documentoIds);

    @EntityGraph(attributePaths = {"documento", "righe", "righe.conto", "righe.anagrafica", "stornoDi", "storno"})
    List<PrimaNota> findAllByDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(LocalDate dal, LocalDate al);

    Optional<PrimaNota> findByChiaveIdempotenza(String chiaveIdempotenza);
    @EntityGraph(attributePaths = {"documento", "righe", "righe.conto", "stornoDi", "storno"})
    Optional<PrimaNota> findFirstByDocumentoIdAndStornoDiIsNullOrderByIdDesc(Long documentoId);

    @EntityGraph(attributePaths = {"documento", "righe", "righe.conto", "stornoDi", "storno"})
    List<PrimaNota> findAllByDocumentoId(Long documentoId);

    boolean existsByDocumentoIdAndStatoIn(Long documentoId, java.util.Collection<StatoPrimaNota> stati);
    boolean existsByRighe_Conto_Id(Long contoId);
    long countByDataRegistrazioneBetweenAndStato(LocalDate dal, LocalDate al, StatoPrimaNota stato);
}
