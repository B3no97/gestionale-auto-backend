package com.example.gestionale_auto.amministrazione.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "admin_anagrafiche", schema = "gestionale_auto",
       indexes = {@Index(name = "idx_admin_anagrafica_denominazione", columnList = "denominazione")})
@Getter
@Setter
@NoArgsConstructor
public class AnagraficaAmministrativa {
    public enum Ruolo { CLIENTE, FORNITORE, ENTRAMBI, ALTRO }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    @Size(max = 160)
    @Column(nullable = false, length = 160)
    private String denominazione;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Ruolo ruolo;

    @Size(max = 30)
    @Column(name = "partita_iva", length = 30)
    private String partitaIva;

    @Size(max = 30)
    @Column(name = "codice_fiscale", length = 30)
    private String codiceFiscale;

    @Size(max = 200)
    @Column(length = 200)
    private String indirizzo;

    @Size(max = 100)
    @Column(length = 100)
    private String comune;

    @Size(max = 10)
    @Column(length = 10)
    private String cap;

    @Size(max = 2)
    @Column(length = 2)
    private String provincia;

    @Email
    @Size(max = 160)
    @Column(length = 160)
    private String email;

    @Size(max = 30)
    @Column(length = 30)
    private String telefono;

    @Size(max = 160)
    @Column(length = 160)
    private String pec;

    @Size(max = 7)
    @Column(name = "codice_sdi", length = 7)
    private String codiceSdi;

    @Column(columnDefinition = "TEXT")
    private String note;

    @Column(nullable = false, updatable = false)
    private Instant creatoIl;

    @Column(nullable = false)
    private Instant modificatoIl;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        creatoIl = now;
        modificatoIl = now;
    }

    @PreUpdate
    void onUpdate() {
        modificatoIl = Instant.now();
    }
}
