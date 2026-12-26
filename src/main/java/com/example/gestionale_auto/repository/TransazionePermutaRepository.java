/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */

package com.example.gestionale_auto.repository;

import com.example.gestionale_auto.model.TransazionePermuta;
import com.example.gestionale_auto.dto.TransazionePermutaCompletaResponse;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TransazionePermutaRepository extends JpaRepository<TransazionePermuta, Long> {

    // ========== QUERY BASE ==========
    
    /**
     * Trova transazione per auto venduta
     */
    Optional<TransazionePermuta> findByAutoVendutaId(Long autoVendutaId);

    /**
     * Trova transazione per auto ricevuta
     */
    Optional<TransazionePermuta> findByAutoRicevutaId(Long autoRicevutaId);

    /**
     * Verifica se un'auto è coinvolta in una permuta
     */
    boolean existsByAutoVendutaIdOrAutoRicevutaId(Long autoVendutaId, Long autoRicevutaId);

    /**
     * Verifica se un'auto è già venduta in permuta
     */
    boolean existsByAutoVendutaId(Long autoVendutaId);

    /**
     * Verifica se un'auto è già ricevuta in permuta
     */
    boolean existsByAutoRicevutaId(Long autoRicevutaId);

    boolean existsByMovimentoVenditaId(Long movimentoVenditaId);

    // ========== QUERY NATIVE PER DATI COMPLETI ==========

    /**
     * Recupera tutte le transazioni con dettagli completi (join diretta: non dipende dalla vista v_permute_complete)
     */
    @Query(value = """
        SELECT 
            tp.id,
            tp.data_transazione,
            tp.prezzo_vendita,
            tp.movimento_vendita_id,
            tp.auto_venduta_id,
            av.marca AS auto_venduta_marca,
            av.modello AS auto_venduta_modello,
            av.targa AS auto_venduta_targa,
            av.stato AS auto_venduta_stato,
            av.anno_immatricolazione AS auto_venduta_anno,
            tp.auto_ricevuta_id,
            ar.marca AS auto_ricevuta_marca,
            ar.modello AS auto_ricevuta_modello,
            ar.targa AS auto_ricevuta_targa,
            ar.stato AS auto_ricevuta_stato,
            ar.anno_immatricolazione AS auto_ricevuta_anno,
            tp.created_at,
            tp.updated_at
        FROM transazioni_permuta tp
        INNER JOIN auto av ON tp.auto_venduta_id = av.id
        INNER JOIN auto ar ON tp.auto_ricevuta_id = ar.id
        ORDER BY tp.data_transazione DESC
        """, nativeQuery = true)
    List<Object[]> findAllComplete();

    /**
     * Recupera transazione completa per ID
     */
    @Query(value = """
        SELECT 
            tp.id,
            tp.data_transazione,
            tp.prezzo_vendita,
            tp.movimento_vendita_id,
            tp.auto_venduta_id,
            av.marca AS auto_venduta_marca,
            av.modello AS auto_venduta_modello,
            av.targa AS auto_venduta_targa,
            av.stato AS auto_venduta_stato,
            av.anno_immatricolazione AS auto_venduta_anno,
            tp.auto_ricevuta_id,
            ar.marca AS auto_ricevuta_marca,
            ar.modello AS auto_ricevuta_modello,
            ar.targa AS auto_ricevuta_targa,
            ar.stato AS auto_ricevuta_stato,
            ar.anno_immatricolazione AS auto_ricevuta_anno,
            tp.created_at,
            tp.updated_at
        FROM transazioni_permuta tp
        INNER JOIN auto av ON tp.auto_venduta_id = av.id
        INNER JOIN auto ar ON tp.auto_ricevuta_id = ar.id
        WHERE tp.id = :id
        """, nativeQuery = true)
    Optional<Object[]> findCompleteById(@Param("id") Long id);

    /**
     * Recupera transazione completa per auto venduta
     */
    @Query(value = """
        SELECT 
            tp.id,
            tp.data_transazione,
            tp.prezzo_vendita,
            tp.movimento_vendita_id,
            tp.auto_venduta_id,
            av.marca AS auto_venduta_marca,
            av.modello AS auto_venduta_modello,
            av.targa AS auto_venduta_targa,
            av.stato AS auto_venduta_stato,
            av.anno_immatricolazione AS auto_venduta_anno,
            tp.auto_ricevuta_id,
            ar.marca AS auto_ricevuta_marca,
            ar.modello AS auto_ricevuta_modello,
            ar.targa AS auto_ricevuta_targa,
            ar.stato AS auto_ricevuta_stato,
            ar.anno_immatricolazione AS auto_ricevuta_anno,
            tp.created_at,
            tp.updated_at
        FROM transazioni_permuta tp
        INNER JOIN auto av ON tp.auto_venduta_id = av.id
        INNER JOIN auto ar ON tp.auto_ricevuta_id = ar.id
        WHERE tp.auto_venduta_id = :autoVendutaId
        """, nativeQuery = true)
    Optional<Object[]> findCompleteByAutoVendutaId(@Param("autoVendutaId") Long autoVendutaId);

    /**
     * Recupera transazione completa per auto ricevuta
     */
    @Query(value = """
        SELECT 
            tp.id,
            tp.data_transazione,
            tp.prezzo_vendita,
            tp.movimento_vendita_id,
            tp.auto_venduta_id,
            av.marca AS auto_venduta_marca,
            av.modello AS auto_venduta_modello,
            av.targa AS auto_venduta_targa,
            av.stato AS auto_venduta_stato,
            av.anno_immatricolazione AS auto_venduta_anno,
            tp.auto_ricevuta_id,
            ar.marca AS auto_ricevuta_marca,
            ar.modello AS auto_ricevuta_modello,
            ar.targa AS auto_ricevuta_targa,
            ar.stato AS auto_ricevuta_stato,
            ar.anno_immatricolazione AS auto_ricevuta_anno,
            tp.created_at,
            tp.updated_at
        FROM transazioni_permuta tp
        INNER JOIN auto av ON tp.auto_venduta_id = av.id
        INNER JOIN auto ar ON tp.auto_ricevuta_id = ar.id
        WHERE tp.auto_ricevuta_id = :autoRicevutaId
        """, nativeQuery = true)
    Optional<Object[]> findCompleteByAutoRicevutaId(@Param("autoRicevutaId") Long autoRicevutaId);
}