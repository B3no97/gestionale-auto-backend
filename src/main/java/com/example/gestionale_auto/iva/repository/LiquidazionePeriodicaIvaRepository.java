package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.LiquidazionePeriodicaIva;
import com.example.gestionale_auto.iva.model.StatoLiquidazionePeriodicaIva;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LiquidazionePeriodicaIvaRepository extends JpaRepository<LiquidazionePeriodicaIva, Long> {
    Optional<LiquidazionePeriodicaIva> findTopByStatoNotAndAlBeforeOrderByAlDesc(
        StatoLiquidazionePeriodicaIva stato, LocalDate data);

    boolean existsByStatoNotAndDalLessThanEqualAndAlGreaterThanEqual(
        StatoLiquidazionePeriodicaIva stato, LocalDate dal, LocalDate al);

    boolean existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
        StatoLiquidazionePeriodicaIva stato, LocalDate dal, LocalDate al);

    List<LiquidazionePeriodicaIva> findAllByOrderByDalDesc();
}
