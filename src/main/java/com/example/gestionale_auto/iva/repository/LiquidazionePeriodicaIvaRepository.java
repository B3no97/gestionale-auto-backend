package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.LiquidazionePeriodicaIva;
import com.example.gestionale_auto.iva.model.StatoLiquidazionePeriodicaIva;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LiquidazionePeriodicaIvaRepository extends JpaRepository<LiquidazionePeriodicaIva, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from LiquidazionePeriodicaIva l where l.id = :id")
    Optional<LiquidazionePeriodicaIva> findByIdForUpdate(@Param("id") Long id);

    Optional<LiquidazionePeriodicaIva> findTopByStatoNotAndAlBeforeOrderByAlDesc(
        StatoLiquidazionePeriodicaIva stato, LocalDate data);

    boolean existsByStatoNotAndDalLessThanEqualAndAlGreaterThanEqual(
        StatoLiquidazionePeriodicaIva stato, LocalDate dal, LocalDate al);

    boolean existsByStatoAndDalLessThanEqualAndAlGreaterThanEqual(
        StatoLiquidazionePeriodicaIva stato, LocalDate dal, LocalDate al);

    List<LiquidazionePeriodicaIva> findAllByOrderByDalDesc();
    List<LiquidazionePeriodicaIva> findAllByDalGreaterThanEqualOrderByDalAsc(LocalDate dal);
    List<LiquidazionePeriodicaIva> findAllByDalBetweenOrderByDalAsc(LocalDate dal, LocalDate al);
}
