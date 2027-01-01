package com.example.gestionale_auto.amministrazione.repository;
import com.example.gestionale_auto.amministrazione.model.ImportazioneZipBatch;
import jakarta.persistence.LockModeType; import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param; import java.util.Optional;
public interface ImportazioneZipBatchRepository extends JpaRepository<ImportazioneZipBatch,Long>{
 Optional<ImportazioneZipBatch> findByHashArchivio(String hash);
 @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select b from ImportazioneZipBatch b where b.id=:id")
 Optional<ImportazioneZipBatch> findByIdForUpdate(@Param("id") Long id);
}