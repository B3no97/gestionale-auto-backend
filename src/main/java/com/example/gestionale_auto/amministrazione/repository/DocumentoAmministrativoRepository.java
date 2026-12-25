package com.example.gestionale_auto.amministrazione.repository;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DocumentoAmministrativoRepository extends JpaRepository<DocumentoAmministrativo, Long> {
    Optional<DocumentoAmministrativo> findByImprontaDocumento(String improntaDocumento);

    @EntityGraph(attributePaths = "anagrafica")
    List<DocumentoAmministrativo> findAllByOrderByDataDocumentoDescIdDesc();
}
