/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.example.gestionale_auto.repository;

import com.example.gestionale_auto.model.AutoVetrina;
import com.example.gestionale_auto.dto.AutoVetrinaRiepilogoDTO;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AutoVetrinaRepository extends JpaRepository<AutoVetrina, Long> {

    /** Proiezione leggera per la tabella del gestionale: non carica immagini né relazioni non necessarie. */
    @Query("SELECT new com.example.gestionale_auto.dto.AutoVetrinaRiepilogoDTO(v.autoId, v.prezzoVendita, v.pubblicata) FROM AutoVetrina v ORDER BY v.autoId")
    List<AutoVetrinaRiepilogoDTO> findAllRiepiloghi();

    // Trova per ID con immagini
    @Query("SELECT v FROM AutoVetrina v LEFT JOIN FETCH v.immagini WHERE v.autoId = :autoId")
    Optional<AutoVetrina> findByIdWithImmagini(@Param("autoId") Long autoId);

    // Trova tutte pubblicate
    @Query("""
        SELECT v 
        FROM AutoVetrina v 
        LEFT JOIN FETCH v.auto a 
        LEFT JOIN FETCH v.immagini 
        WHERE v.pubblicata = true
        ORDER BY a.annoImmatricolazione DESC
    """)
    List<AutoVetrina> findAllPubblicateOrderByAnnoDesc();

    // Annunci pubblici e ancora disponibili (per la sitemap): senza immagini, la query è leggera
    @Query("""
        SELECT v
        FROM AutoVetrina v
        JOIN FETCH v.auto a
        WHERE v.pubblicata = true
          AND a.stato <> com.example.gestionale_auto.model.Auto.StatoAuto.Venduta
        ORDER BY v.autoId
    """)
    List<AutoVetrina> findPubblicateDisponibili();

    // Verifica se auto ha vetrina
    boolean existsByAutoId(Long autoId);

    // Conta auto pubblicate
    long countByPubblicata(Boolean pubblicata);

    // Elimina per auto ID
    void deleteByAutoId(Long autoId);
}