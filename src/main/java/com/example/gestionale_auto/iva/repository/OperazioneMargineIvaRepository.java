package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.OperazioneMargineIva;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.time.LocalDate;

public interface OperazioneMargineIvaRepository extends JpaRepository<OperazioneMargineIva, Long> {
    @EntityGraph(attributePaths = {"auto", "documento"})
    List<OperazioneMargineIva> findAllByOrderByDataOperazioneDescIdDesc();

    @EntityGraph(attributePaths = {"auto", "documento"})
    List<OperazioneMargineIva> findAllByDocumentoIdIn(Collection<Long> documentoIds);

    Optional<OperazioneMargineIva> findTopByAnnoProtocolloOrderByNumeroProtocolloDesc(Integer annoProtocollo);

    @EntityGraph(attributePaths = {"auto", "documento"})
    List<OperazioneMargineIva> findAllByAutoIdOrderByDataOperazioneDescIdDesc(Long autoId);

    @EntityGraph(attributePaths = {"auto", "documento"})
    List<OperazioneMargineIva> findAllByStatoAndDataOperazioneLessThanEqualOrderByDataOperazioneAscIdAsc(
        com.example.gestionale_auto.iva.model.StatoOperazioneMargineIva stato, LocalDate dataOperazione);

    @EntityGraph(attributePaths = {"auto", "documento"})
    List<OperazioneMargineIva> findAllByStatoAndDataOperazioneBetweenOrderByDataOperazioneAscIdAsc(
        com.example.gestionale_auto.iva.model.StatoOperazioneMargineIva stato, LocalDate dal, LocalDate al);

    @EntityGraph(attributePaths = {"auto", "documento"})
    List<OperazioneMargineIva> findAllByDataOperazioneBetweenOrderByDataOperazioneAscIdAsc(
        LocalDate dal, LocalDate al);

    @EntityGraph(attributePaths = {"auto", "documento"})
    List<OperazioneMargineIva> findAllByDocumentoId(Long documentoId);

    boolean existsByDocumentoIdAndStatoNot(Long documentoId,
        com.example.gestionale_auto.iva.model.StatoOperazioneMargineIva stato);

    Optional<OperazioneMargineIva> findByDocumentoIdAndAutoIdAndTipo(Long documentoId, Long autoId,
                                                                     com.example.gestionale_auto.iva.model.TipoOperazioneMargineIva tipo);
}
