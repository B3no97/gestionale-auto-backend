package com.example.gestionale_auto.amministrazione.repository;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface DocumentoAmministrativoRepository extends JpaRepository<DocumentoAmministrativo, Long> {
    @EntityGraph(attributePaths = "anagrafica")
    List<DocumentoAmministrativo> findAllByOrderByDataDocumentoDescIdDesc();

    @EntityGraph(attributePaths = "anagrafica")
    List<DocumentoAmministrativo> findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
        LocalDate dal, LocalDate al);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM DocumentoAmministrativo d WHERE d.id = :id")
    Page<DocumentoAmministrativo> findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
        LocalDate dal, LocalDate al, Pageable pageable);

    java.util.Optional<DocumentoAmministrativo> findByIdForUpdate(@Param("id") Long id);

    java.util.Optional<DocumentoAmministrativo> findFirstByDatiEstrattiContaining(String marker);
}
