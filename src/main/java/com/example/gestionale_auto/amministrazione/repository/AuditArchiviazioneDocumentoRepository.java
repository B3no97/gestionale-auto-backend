package com.example.gestionale_auto.amministrazione.repository;
import com.example.gestionale_auto.amministrazione.model.AuditArchiviazioneDocumento;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface AuditArchiviazioneDocumentoRepository extends JpaRepository<AuditArchiviazioneDocumento,Long> {
 List<AuditArchiviazioneDocumento> findAllByDocumentoIdOrderByCreatoIlDesc(Long documentoId);
}
