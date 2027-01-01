package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.PropostaF24Iva;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface PropostaF24IvaRepository extends JpaRepository<PropostaF24Iva, Long> {
    Optional<PropostaF24Iva> findByChiaveIdempotenza(String chiaveIdempotenza);
    java.util.List<PropostaF24Iva> findAllByLiquidazioneIdOrderByCreataIlDesc(Long liquidazioneId);
}
