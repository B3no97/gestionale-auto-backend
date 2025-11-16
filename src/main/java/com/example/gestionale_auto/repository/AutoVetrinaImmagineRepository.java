/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.example.gestionale_auto.repository;

import com.example.gestionale_auto.model.AutoVetrinaImmagine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AutoVetrinaImmagineRepository extends JpaRepository<AutoVetrinaImmagine, Long> {

    // Trova immagini per auto ID
    List<AutoVetrinaImmagine> findByAutoVetrinaAutoIdOrderByOrdineAsc(Long autoId);

    // Elimina tutte le immagini di un'auto
    @Modifying
    @Query("DELETE FROM AutoVetrinaImmagine i WHERE i.autoVetrina.autoId = :autoId")
    void deleteAllByAutoId(@Param("autoId") Long autoId);

    // Conta immagini per auto
    long countByAutoVetrinaAutoId(Long autoId);
}