package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.OperazioneMargineIva;
import com.example.gestionale_auto.iva.model.StatoOperazioneMargineIva;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OperazioneMargineIvaRepository extends JpaRepository<OperazioneMargineIva, Long> {
    @EntityGraph(attributePaths = {"auto", "documento"})
    List<OperazioneMargineIva> findAllByOrderByDataOperazioneDescIdDesc();

    @EntityGraph(attributePaths = {"auto", "documento"})
    List<OperazioneMargineIva> findAllByAutoIdOrderByDataOperazioneDescIdDesc(Long autoId);

    @EntityGraph(attributePaths = {"auto", "documento"})
    List<OperazioneMargineIva> findAllByDataOperazioneLessThanEqualOrderByDataOperazioneAscIdAsc(LocalDate data);

    @EntityGraph(attributePaths = {"auto", "documento"})
    List<OperazioneMargineIva> findAllByStatoAndDataOperazioneBetweenOrderByDataOperazioneAscIdAsc(
        StatoOperazioneMargineIva stato, LocalDate dal, LocalDate al);

    boolean existsByAutoIdAndStatoNot(Long autoId, com.example.gestionale_auto.iva.model.StatoOperazioneMargineIva stato);

    Optional<OperazioneMargineIva> findByDocumentoIdAndAutoIdAndTipo(Long documentoId, Long autoId,
                                                                     com.example.gestionale_auto.iva.model.TipoOperazioneMargineIva tipo);
}
