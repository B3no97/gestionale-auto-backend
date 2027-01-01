package com.example.gestionale_auto.iva.repository;
import com.example.gestionale_auto.iva.model.OperazioneIdempotenteIva;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
public interface OperazioneIdempotenteIvaRepository extends JpaRepository<OperazioneIdempotenteIva, Long> {
    Optional<OperazioneIdempotenteIva> findByAmbitoAndChiave(String ambito, String chiave);
}