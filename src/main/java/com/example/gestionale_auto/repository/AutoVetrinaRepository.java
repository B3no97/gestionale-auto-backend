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
import java.time.LocalDate;

@Repository
public interface AutoVetrinaRepository extends JpaRepository<AutoVetrina, Long> {

    /** Proiezione leggera per la tabella del gestionale: non carica immagini né relazioni non necessarie. */
    @Query("SELECT new com.example.gestionale_auto.dto.AutoVetrinaRiepilogoDTO(v.autoId, v.prezzoVendita, v.pubblicata) FROM AutoVetrina v ORDER BY v.autoId")
    List<AutoVetrinaRiepilogoDTO> findAllRiepiloghi();

    // Trova per ID con immagini
    @Query("SELECT v FROM AutoVetrina v LEFT JOIN FETCH v.immagini WHERE v.autoId = :autoId")
    Optional<AutoVetrina> findByIdWithImmagini(@Param("autoId") Long autoId);

    // Annunci pubblici: disponibili oppure venduti negli ultimi tre mesi.
    @Query("""
        SELECT DISTINCT v
        FROM AutoVetrina v
        JOIN FETCH v.auto a
        LEFT JOIN FETCH v.immagini
        WHERE v.pubblicata = true
          AND (
            a.stato = com.example.gestionale_auto.model.Auto.StatoAuto.Disponibile
            OR (
              a.stato = com.example.gestionale_auto.model.Auto.StatoAuto.Venduta
              AND EXISTS (
                SELECT m.id FROM Movimento m
                WHERE m.veicoloId = a.id
                  AND m.tipo = com.example.gestionale_auto.model.Movimento.TipoMovimento.Ricavo
                  AND LOWER(TRIM(m.categoria)) IN ('vendita', 'vendita con permuta')
                  AND m.data >= :dataLimite
              )
            )
          )
        ORDER BY a.annoImmatricolazione DESC
    """)
    List<AutoVetrina> findAllPubblicateAmmissibili(@Param("dataLimite") LocalDate dataLimite);

    @Query("""
        SELECT DISTINCT v
        FROM AutoVetrina v
        JOIN FETCH v.auto a
        LEFT JOIN FETCH v.immagini
        WHERE v.autoId = :autoId
          AND v.pubblicata = true
          AND (
            a.stato = com.example.gestionale_auto.model.Auto.StatoAuto.Disponibile
            OR (
              a.stato = com.example.gestionale_auto.model.Auto.StatoAuto.Venduta
              AND EXISTS (
                SELECT m.id FROM Movimento m
                WHERE m.veicoloId = a.id
                  AND m.tipo = com.example.gestionale_auto.model.Movimento.TipoMovimento.Ricavo
                  AND LOWER(TRIM(m.categoria)) IN ('vendita', 'vendita con permuta')
                  AND m.data >= :dataLimite
              )
            )
          )
    """)
    Optional<AutoVetrina> findPubblicataAmmissibileByAutoId(
        @Param("autoId") Long autoId, @Param("dataLimite") LocalDate dataLimite);

    // Per la sitemap: stesso criterio della vetrina pubblica, senza caricare le immagini.
    @Query("""
        SELECT v
        FROM AutoVetrina v
        JOIN FETCH v.auto a
        WHERE v.pubblicata = true
          AND (
            a.stato = com.example.gestionale_auto.model.Auto.StatoAuto.Disponibile
            OR (
              a.stato = com.example.gestionale_auto.model.Auto.StatoAuto.Venduta
              AND EXISTS (
                SELECT m.id FROM Movimento m
                WHERE m.veicoloId = a.id
                  AND m.tipo = com.example.gestionale_auto.model.Movimento.TipoMovimento.Ricavo
                  AND LOWER(TRIM(m.categoria)) IN ('vendita', 'vendita con permuta')
                  AND m.data >= :dataLimite
              )
            )
          )
        ORDER BY v.autoId
    """)
    List<AutoVetrina> findPubblicateAmmissibiliPerSitemap(@Param("dataLimite") LocalDate dataLimite);

    // Individua gli annunci pubblicati che non rispettano più la regola dei tre mesi.
    @Query("""
        SELECT v.autoId
        FROM AutoVetrina v
        JOIN v.auto a
        WHERE v.pubblicata = true
          AND a.stato = com.example.gestionale_auto.model.Auto.StatoAuto.Venduta
          AND NOT EXISTS (
            SELECT m.id FROM Movimento m
            WHERE m.veicoloId = a.id
              AND m.tipo = com.example.gestionale_auto.model.Movimento.TipoMovimento.Ricavo
              AND LOWER(TRIM(m.categoria)) IN ('vendita', 'vendita con permuta')
              AND m.data >= :dataLimite
          )
    """)
    List<Long> findIdsPubblicatiVendutiNonAmmissibili(@Param("dataLimite") LocalDate dataLimite);

    // Verifica se auto ha vetrina
    boolean existsByAutoId(Long autoId);

    // Conta auto pubblicate
    long countByPubblicata(Boolean pubblicata);

    // Elimina per auto ID
    void deleteByAutoId(Long autoId);
}