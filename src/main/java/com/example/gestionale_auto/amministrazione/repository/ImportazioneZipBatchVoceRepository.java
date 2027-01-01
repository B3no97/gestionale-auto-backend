package com.example.gestionale_auto.amministrazione.repository;
import com.example.gestionale_auto.amministrazione.model.ImportazioneZipBatchVoce;
import org.springframework.data.jpa.repository.JpaRepository; import java.util.List; import java.util.Optional;
public interface ImportazioneZipBatchVoceRepository extends JpaRepository<ImportazioneZipBatchVoce,Long>{
 Optional<ImportazioneZipBatchVoce> findByBatchIdAndPercorsoEntry(Long batchId,String percorsoEntry);
 List<ImportazioneZipBatchVoce> findAllByBatchIdOrderByIdAsc(Long batchId);
 long countByBatchIdAndStato(Long batchId,String stato);
}