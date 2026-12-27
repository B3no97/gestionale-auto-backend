package com.example.gestionale_auto.amministrazione.repository;

import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ImportazioneDocumentaleRepository extends JpaRepository<ImportazioneDocumentale, Long> {
    List<ImportazioneDocumentale> findTop100ByStatoInOrderByCreatoIlDesc(List<ImportazioneDocumentale.Stato> stati);
    @Query("SELECT i.id FROM ImportazioneDocumentale i ORDER BY i.creatoIl DESC")
    List<Long> findRecentIds(org.springframework.data.domain.Pageable pageable);

    Optional<ImportazioneDocumentale> findFirstBySha256OrderByCreatoIlDesc(String sha256);
    List<ImportazioneDocumentale> findAllBySha256(String sha256);
    long countByStato(ImportazioneDocumentale.Stato stato);

    List<ImportazioneDocumentale> findAllByDocumentoId(Long documentoId);
    List<ImportazioneDocumentale> findAllByDocumentoIdIn(List<Long> documentoIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM ImportazioneDocumentale i WHERE i.id = :id")
    Optional<ImportazioneDocumentale> findByIdForUpdate(@Param("id") Long id);
}
