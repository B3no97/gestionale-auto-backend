package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.PropostaF24AnnualeIva;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface PropostaF24AnnualeIvaRepository extends JpaRepository<PropostaF24AnnualeIva, Long> {
    Optional<PropostaF24AnnualeIva> findByChiaveIdempotenza(String chiaveIdempotenza);
    Optional<PropostaF24AnnualeIva> findByChiaveUnivocaTributo(String chiaveUnivocaTributo);
    java.util.List<PropostaF24AnnualeIva> findAllByAnnoRiferimentoOrderByCreataIlDesc(Integer annoRiferimento);
    java.util.List<PropostaF24AnnualeIva> findAllByAnnoRiferimentoAndCodiceTributoOrderByCreataIlDesc(
        Integer annoRiferimento, String codiceTributo);
}
