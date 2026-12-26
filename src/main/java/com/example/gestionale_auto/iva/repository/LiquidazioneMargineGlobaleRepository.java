package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.LiquidazioneMargineGlobale;
import com.example.gestionale_auto.iva.model.StatoLiquidazioneMargineGlobale;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LiquidazioneMargineGlobaleRepository extends JpaRepository<LiquidazioneMargineGlobale, Long> {
    Optional<LiquidazioneMargineGlobale> findByDalAndAl(LocalDate dal, LocalDate al);

    Optional<LiquidazioneMargineGlobale> findTopByStatoNotAndAlBeforeOrderByAlDesc(
        StatoLiquidazioneMargineGlobale stato, LocalDate data);

    boolean existsByStatoNotAndDalLessThanEqualAndAlGreaterThanEqual(
        StatoLiquidazioneMargineGlobale stato, LocalDate dal, LocalDate al);

    boolean existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
        StatoLiquidazioneMargineGlobale stato, LocalDate dal, LocalDate al);

    List<LiquidazioneMargineGlobale> findAllByOrderByDalDesc();
}
