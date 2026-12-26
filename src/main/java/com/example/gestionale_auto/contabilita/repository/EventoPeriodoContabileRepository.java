package com.example.gestionale_auto.contabilita.repository;

import com.example.gestionale_auto.contabilita.model.EventoPeriodoContabile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EventoPeriodoContabileRepository extends JpaRepository<EventoPeriodoContabile, Long> {
    List<EventoPeriodoContabile> findAllByPeriodoIdOrderByCreatoIlDesc(Long periodoId);
}
