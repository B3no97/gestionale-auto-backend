package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.RegimeIvaVeicolo;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RegimeIvaVeicoloRepository extends JpaRepository<RegimeIvaVeicolo, Long> {
    @EntityGraph(attributePaths = {"auto", "documentoAcquisto"})
    Optional<RegimeIvaVeicolo> findByAutoId(Long autoId);

    @EntityGraph(attributePaths = {"auto", "documentoAcquisto"})
    List<RegimeIvaVeicolo> findAllByOrderByModificatoIlDesc();
}
