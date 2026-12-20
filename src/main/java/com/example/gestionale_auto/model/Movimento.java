/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.example.gestionale_auto.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "movimenti_veicolo")
public class Movimento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotNull(message = "Il veicolo è obbligatorio")
    @Column(name = "veicolo_id", nullable = false)
    private Long veicoloId;

    @NotBlank(message = "La targa del veicolo è obbligatoria")
    @Column(name = "veicolo_targa", nullable = false)
    private String veicoloTarga;

    @NotNull(message = "Il tipo di movimento è obbligatorio")
    @Column(name = "tipo", nullable = false)
    @Enumerated(EnumType.STRING)
    private TipoMovimento tipo; // Costo o Ricavo

    @NotBlank(message = "La categoria è obbligatoria")
    @Column(name = "categoria", nullable = false)
    private String categoria;

    @Size(max = 255, message = "La descrizione può avere al massimo 255 caratteri")
    @Column(name = "descrizione")
    private String descrizione;

    @NotNull(message = "La data è obbligatoria")
    @Column(name = "data_movimento", nullable = false)
    private LocalDate data;

    @NotNull(message = "L'importo è obbligatorio")
    @Column(name = "importo", nullable = false, precision = 12, scale = 2)
    private BigDecimal importo;

    // Costruttori
    public Movimento() {}

    public Movimento(Long veicoloId, String veicoloTarga, TipoMovimento tipo, String categoria,
                     String descrizione, LocalDate data, BigDecimal importo) {
        this.veicoloId = veicoloId;
        this.veicoloTarga = veicoloTarga;
        this.tipo = tipo;
        this.categoria = categoria;
        this.descrizione = descrizione;
        this.data = data;
        this.importo = importo;
    }

    // Getter e Setter
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getVeicoloId() {
        return veicoloId;
    }

    public void setVeicoloId(Long veicoloId) {
        this.veicoloId = veicoloId;
    }

    public String getVeicoloTarga() {
        return veicoloTarga;
    }

    public void setVeicoloTarga(String veicoloTarga) {
        this.veicoloTarga = veicoloTarga;
    }

    public TipoMovimento getTipo() {
        return tipo;
    }

    public void setTipo(TipoMovimento tipo) {
        this.tipo = tipo;
    }

    public String getCategoria() {
        return categoria;
    }

    public void setCategoria(String categoria) {
        this.categoria = categoria;
    }

    public String getDescrizione() {
        return descrizione;
    }

    public void setDescrizione(String descrizione) {
        this.descrizione = descrizione;
    }

    public LocalDate getData() {
        return data;
    }

    public void setData(LocalDate data) {
        this.data = data;
    }

    public BigDecimal getImporto() {
        return importo;
    }

    public void setImporto(BigDecimal importo) {
        this.importo = importo;
    }

    // Enum per il tipo di movimento
    public enum TipoMovimento {
        Costo,
        Ricavo
    }
}
