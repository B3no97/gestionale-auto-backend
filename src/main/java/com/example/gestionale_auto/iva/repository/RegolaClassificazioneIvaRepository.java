package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.RegolaClassificazioneIva;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface RegolaClassificazioneIvaRepository extends JpaRepository<RegolaClassificazioneIva, Long> {
    List<RegolaClassificazioneIva> findAllByOrderByCodiceRegolaAscVersioneDesc();
    List<RegolaClassificazioneIva> findAllByStatoOrderByPrioritaAsc(RegolaClassificazioneIva.Stato stato);
    List<RegolaClassificazioneIva> findByCodiceRegolaOrderByVersioneDesc(String codiceRegola);
    boolean existsByStatoAndPrioritaAndValidaDalLessThanEqualAndValidaAlGreaterThanEqual(
        RegolaClassificazioneIva.Stato stato, Integer priorita, java.time.LocalDate dal, java.time.LocalDate al);
}
