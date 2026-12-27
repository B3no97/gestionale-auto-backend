package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.EsempioApprendimentoIva;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.time.LocalDate;

public interface EsempioApprendimentoIvaRepository extends JpaRepository<EsempioApprendimentoIva,Long> {
    boolean existsByDocumentoIdAndVersioneRevisioneAndNumeroRiga(Long documentoId,Integer versioneRevisione,Integer numeroRiga);\n    java.util.Optional<EsempioApprendimentoIva> findByFingerprint(String fingerprint);\n    List<EsempioApprendimentoIva> findAllByDocumentoIdOrderByConfermatoIlDescIdDesc(Long documentoId);
    boolean existsByPivaFornitoreAndTipoDocumentoAndNumeroDocumentoAndDataDocumentoAndNumeroRigaAndDocumentoIdNot(
        String pivaFornitore,String tipoDocumento,String numeroDocumento,LocalDate dataDocumento,Integer numeroRiga,Long documentoId);
    List<EsempioApprendimentoIva> findAllByOrderByConfermatoIlAscIdAsc();
    List<EsempioApprendimentoIva> findTop500ByOrderByConfermatoIlDescIdDesc();
    List<EsempioApprendimentoIva> findByPatternKeyOrderByConfermatoIlAscIdAsc(String patternKey);
    long countByPatternKey(String patternKey);
    long countByCategoria(String categoria);
}
