package com.example.gestionale_auto.tesoreria.repository;
import com.example.gestionale_auto.tesoreria.model.AllocazionePagamento;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.math.BigDecimal;
import java.util.Optional;
public interface AllocazionePagamentoRepository extends JpaRepository<AllocazionePagamento, Long> {
 Optional<AllocazionePagamento> findByChiaveIdempotenza(String chiaveIdempotenza);
 @Query("select coalesce(sum(a.importo), 0) from AllocazionePagamento a where a.partita.id = :partitaId") BigDecimal sommaPerPartita(@Param("partitaId") Long partitaId);
 @Query("select coalesce(sum(a.importo), 0) from AllocazionePagamento a where a.movimento.id = :movimentoId") BigDecimal sommaPerMovimento(@Param("movimentoId") Long movimentoId);
}
