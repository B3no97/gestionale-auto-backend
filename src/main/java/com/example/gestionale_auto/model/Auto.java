package com.example.gestionale_auto.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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

    @NotBlank(message = "La marca è obbligatoria")
    @Size(max = 50, message = "La marca può avere al massimo 50 caratteri")
    @Column(length = 50, nullable = false)
    private String marca;

    @NotBlank(message = "Il modello è obbligatorio")
    @Size(max = 50, message = "Il modello può avere al massimo 50 caratteri")
    @Column(length = 50, nullable = false)
    private String modello;

    @NotBlank(message = "La targa è obbligatoria")
    @Size(max = 15, message = "La targa può avere al massimo 15 caratteri")
    @Column(length = 15, nullable = false, unique = true)
    private String targa;

    /** Numero di identificazione del veicolo (VIN), quando rilevato o verificato. */
    @Size(max = 17, message = "Il telaio può avere al massimo 17 caratteri")
    @Column(length = 17, unique = true)
    private String telaio;

    @NotNull(message = "La data di acquisto è obbligatoria")
    @Column(name = "data_acquisto", nullable = false)
    private LocalDate dataAcquisto;

    @Column(name = "anno_immatricolazione")
    private Integer annoImmatricolazione;

    /** Data di scadenza della revisione; null se non ancora censita. */
    @Column(name = "data_scadenza_revisione")
    private LocalDate dataScadenzaRevisione;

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

    @NotNull(message = "Lo stato è obbligatorio")
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatoAuto stato;

    // Enum interno per lo stato dell'auto
    public enum StatoAuto {
        Disponibile,
        Venduta
    }
}
