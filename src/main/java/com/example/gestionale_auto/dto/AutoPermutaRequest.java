package com.example.gestionale_auto.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Dati anagrafici ammessi per la creazione dell'auto ricevuta in permuta. */
@Data
@NoArgsConstructor
public class AutoPermutaRequest {

    @NotBlank @Size(max = 50)
    private String marca;

    @NotBlank @Size(max = 50)
    private String modello;

    @NotBlank @Size(max = 15)
    private String targa;

    @Size(max = 17)
    private String telaio;

    private Integer annoImmatricolazione;
    private Integer chilometraggio;
    private Integer potenzaKw;
    private Integer cilindrataCc;

    @Size(max = 20)
    private String carburante;

    @Size(max = 20)
    private String cambio;

    @Size(max = 20)
    private String colore;

    @NotNull
    private LocalDate dataAcquisto;

    private LocalDate dataScadenzaRevisione;
}
