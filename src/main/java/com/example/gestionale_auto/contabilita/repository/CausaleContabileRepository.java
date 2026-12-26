package com.example.gestionale_auto.contabilita.repository;

import com.example.gestionale_auto.contabilita.model.CausaleContabile;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CausaleContabileRepository extends JpaRepository<CausaleContabile, Long> {
    @EntityGraph(attributePaths = {"righe", "righe.conto"})
    List<CausaleContabile> findAllByOrderByCodiceAsc();

    @EntityGraph(attributePaths = {"righe", "righe.conto"})
    @Override
    Optional<CausaleContabile> findById(Long id);

    Optional<CausaleContabile> findByCodiceIgnoreCase(String codice);

    @EntityGraph(attributePaths = {"righe", "righe.conto", "anagrafica"})
    List<CausaleContabile> findAllByTipoDocumentoAndAttivaTrueOrderByIdAsc(
        com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo.Tipo tipoDocumento);

}
