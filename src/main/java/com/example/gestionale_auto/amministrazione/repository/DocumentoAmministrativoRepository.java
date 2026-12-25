package com.example.gestionale_auto.amministrazione.repository;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DocumentoAmministrativoRepository extends JpaRepository<DocumentoAmministrativo, Long> {
    @EntityGraph(attributePaths = "anagrafica")
    List<DocumentoAmministrativo> findAllByOrderByDataDocumentoDescIdDesc();
}
