package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.EventoRegistrazioneIva;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EventoRegistrazioneIvaRepository extends JpaRepository<EventoRegistrazioneIva, Long> {
    List<EventoRegistrazioneIva> findAllByRegistrazioneIdOrderByCreatoIlDesc(Long registrazioneId);
}
