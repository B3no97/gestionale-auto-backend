package com.example.gestionale_auto.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import java.time.LocalDate;

@Entity
@Table(name = "auto", schema = "gestionale_auto")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Auto {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 50, nullable = false)
    private String marca;

    @Column(length = 50, nullable = false)
    private String modello;

    @Column(length = 15, nullable = false, unique = true)
    private String targa;

    @Column(name = "data_acquisto", nullable = false)
    private LocalDate dataAcquisto;

    @Column(name = "anno_immatricolazione")
    private Integer annoImmatricolazione;

    @Column
    private Integer chilometraggio;
    
    @Column
    private Integer potenzaKw;
        
    @Column
    private Integer cilindrataCc;

    @Column(length = 20)
    private String carburante;

    @Column(length = 20)
    private String cambio;

    @Column(length = 20)
    private String colore;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatoAuto stato;

    // Enum interno per lo stato dell'auto
    public enum StatoAuto {
        Disponibile,
        Venduta
    }
}
