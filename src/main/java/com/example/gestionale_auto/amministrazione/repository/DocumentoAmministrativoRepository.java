package com.example.gestionale_auto.amministrazione.repository;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DocumentoAmministrativoRepository extends JpaRepository<DocumentoAmministrativo, Long> {
    @EntityGraph(attributePaths = "anagrafica")
    List<DocumentoAmministrativo> findAllByOrderByDataDocumentoDescIdDesc();

    @EntityGraph(attributePaths = "anagrafica")
    List<DocumentoAmministrativo> findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
        LocalDate dal, LocalDate al);

    Page<DocumentoAmministrativo> findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
        LocalDate dal, LocalDate al, Pageable pageable);

    @EntityGraph(attributePaths = "anagrafica")
    List<DocumentoAmministrativo> findAllByDataDocumentoBetweenAndStatoNotOrderByDataDocumentoAscIdAsc(
        LocalDate dal, LocalDate al, DocumentoAmministrativo.Stato stato);



    @EntityGraph(attributePaths = "anagrafica")
    List<DocumentoAmministrativo> findAllByDataDocumentoBetweenAndStatoNotAndDatiEstrattiIsNullOrderByDataDocumentoAscIdAsc(
        LocalDate dal, LocalDate al, DocumentoAmministrativo.Stato stato);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM DocumentoAmministrativo d WHERE d.id = :id")
    Optional<DocumentoAmministrativo> findByIdForUpdate(@Param("id") Long id);

    List<DocumentoAmministrativo> findAllByDatiEstrattiContaining(String marker);

    long countByAnagraficaIdAndStatoNot(Long anagraficaId, DocumentoAmministrativo.Stato stato);

    Optional<DocumentoAmministrativo> findFirstByDatiEstrattiContaining(String marker);
}
