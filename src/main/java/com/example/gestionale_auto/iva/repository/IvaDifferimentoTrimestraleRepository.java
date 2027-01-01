package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.IvaDifferimentoTrimestrale;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface IvaDifferimentoTrimestraleRepository extends JpaRepository<IvaDifferimentoTrimestrale, Long> {
    Optional<IvaDifferimentoTrimestrale> findByLiquidazioneId(Long liquidazioneId);
    Optional<IvaDifferimentoTrimestrale> findTopByAnnoAndTrimestreLessThanAndStatoOrderByTrimestreDesc(
        Integer anno, Integer trimestre, String stato);
    List<IvaDifferimentoTrimestrale> findAllByLiquidazioneRiscossioneIdOrderByTrimestreAscIdAsc(Long liquidazioneId);
    List<IvaDifferimentoTrimestrale> findAllByOrderByAnnoDescTrimestreDesc();
}
