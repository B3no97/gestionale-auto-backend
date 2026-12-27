package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.RegistrazioneIva;
import com.example.gestionale_auto.iva.model.StatoRegistrazioneIva;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RegistrazioneIvaRepository extends JpaRepository<RegistrazioneIva, Long> {
    @EntityGraph(attributePaths = {"documento", "righe"})
    Optional<RegistrazioneIva> findByDocumentoId(Long documentoId);

    boolean existsByDocumentoIdAndStatoNot(Long documentoId, StatoRegistrazioneIva stato);

    boolean existsByDocumentoIdAndStatoNotIn(Long documentoId, java.util.Collection<StatoRegistrazioneIva> stati);

    @EntityGraph(attributePaths = {"documento", "righe"})
    List<RegistrazioneIva> findAllByOrderByDataRegistrazioneDescIdDesc();

    @EntityGraph(attributePaths = {"documento", "righe"})
    List<RegistrazioneIva> findAllByDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(
        LocalDate dal, LocalDate al);

    @EntityGraph(attributePaths = {"documento", "righe"})
    List<RegistrazioneIva> findAllByStatoAndDataRegistrazioneBetweenOrderByDataRegistrazioneAscIdAsc(
        StatoRegistrazioneIva stato, LocalDate dal, LocalDate al);
}
