package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.EventoOperazioneMargineIva;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EventoOperazioneMargineIvaRepository extends JpaRepository<EventoOperazioneMargineIva, Long> {
    List<EventoOperazioneMargineIva> findAllByOperazioneIdOrderByCreatoIlDesc(Long operazioneId);
}
