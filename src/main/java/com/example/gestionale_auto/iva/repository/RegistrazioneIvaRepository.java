package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.RegistrazioneIva;
import com.example.gestionale_auto.iva.model.StatoRegistrazioneIva;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RegistrazioneIvaRepository extends JpaRepository<RegistrazioneIva, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RegistrazioneIva r JOIN FETCH r.documento WHERE r.id = :id")
    Optional<RegistrazioneIva> findByIdForUpdate(@Param("id") Long id);
    @EntityGraph(attributePaths = {"documento", "righe"})
    Optional<RegistrazioneIva> findByDocumentoId(Long documentoId);

    Optional<RegistrazioneIva> findTopByRegistroProtocolloAndAnnoProtocolloOrderByDataRegistrazioneDescNumeroProtocolloDesc(\n        String registroProtocollo, Integer annoProtocollo);\n\n    Optional<RegistrazioneIva> findTopByRegistroProtocolloAndAnnoProtocolloOrderByNumeroProtocolloDesc(
        String registroProtocollo, Integer annoProtocollo);

    boolean existsByDocumentoIdAndStatoNot(Long documentoId, StatoRegistrazioneIva stato);

    boolean existsByDocumentoIdAndStatoNotIn(Long documentoId, java.util.Collection<StatoRegistrazioneIva> stati);

    @EntityGraph(attributePaths = {"documento", "righe"})
    List<RegistrazioneIva> findAllByOrderByDataRegistrazioneDescIdDesc();

    @EntityGraph(attributePaths = {"documento", "righe"})
    List<RegistrazioneIva> findAllByDocumentoIdIn(Collection<Long> documentoIds);

    @EntityGraph(attributePaths = {"documento", "righe"})
    List<RegistrazioneIva> findAllByDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(
        LocalDate dal, LocalDate al);

    @EntityGraph(attributePaths = {"documento", "righe"})
    List<RegistrazioneIva> findAllByStatoAndDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(
        StatoRegistrazioneIva stato, LocalDate dal, LocalDate al);
}
