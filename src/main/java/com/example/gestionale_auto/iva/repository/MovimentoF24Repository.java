package com.example.gestionale_auto.iva.repository;

import com.example.gestionale_auto.iva.model.MovimentoF24;
import com.example.gestionale_auto.iva.model.StatoMovimentoF24;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface MovimentoF24Repository extends JpaRepository<MovimentoF24, Long> {
    List<MovimentoF24> findAllByOrderByDataPagamentoDescIdDesc();

    List<MovimentoF24> findAllByLiquidazioneIdAndStatoOrderByDataPagamentoAscIdAsc(
        Long liquidazioneId, StatoMovimentoF24 stato);

    List<MovimentoF24> findAllByCodiceTributoAndAnnoRiferimentoAndStato(String codiceTributo, Integer annoRiferimento, StatoMovimentoF24 stato);

    List<MovimentoF24> findAllByDataPagamentoBetweenOrderByDataPagamentoAscIdAsc(
        LocalDate dal, LocalDate al);

    boolean existsByDataPagamentoBetweenAndStatoNot(LocalDate dal, LocalDate al, StatoMovimentoF24 stato);
}
