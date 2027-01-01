package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.LiquidazioneRettificaIva;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LiquidazioneRettificaIvaRepository extends JpaRepository<LiquidazioneRettificaIva, Long> {
    Optional<LiquidazioneRettificaIva> findTopByLiquidazioneIdOrderByVersioneDesc(Long liquidazioneId);
    long countByLiquidazioneId(Long liquidazioneId);
    List<LiquidazioneRettificaIva> findAllByLiquidazioneIdOrderByVersioneAsc(Long liquidazioneId);
    Optional<LiquidazioneRettificaIva> findTopByPeriodoAlBeforeOrderByPeriodoAlDesc(LocalDate data);
    List<LiquidazioneRettificaIva> findAllByPeriodoDalGreaterThanEqualOrderByPeriodoDalAsc(LocalDate data);
}
