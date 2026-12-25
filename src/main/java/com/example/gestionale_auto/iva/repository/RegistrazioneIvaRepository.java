package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.RegistrazioneIva;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RegistrazioneIvaRepository extends JpaRepository<RegistrazioneIva, Long> {
    @EntityGraph(attributePaths = {"documento", "righe"})
    Optional<RegistrazioneIva> findByDocumentoId(Long documentoId);

    @EntityGraph(attributePaths = {"documento", "righe"})
    List<RegistrazioneIva> findAllByOrderByDataRegistrazioneDescIdDesc();
}
