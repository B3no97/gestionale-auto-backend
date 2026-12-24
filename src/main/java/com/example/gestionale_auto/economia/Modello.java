package com.example.gestionale_auto.economia;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Dati di ingresso e risultati dei calcoli economici. */
public final class Modello {
    private Modello() {}

    public record Veicolo(Long id, String targa, String marca, String modello, String stato, LocalDate dataAcquisto) {}

    public record Voce(Long id, Long veicoloId, boolean costo, String categoria, LocalDate data, BigDecimal importo) {}

    public record Annuncio(Long veicoloId, BigDecimal prezzo, boolean pubblicato) {}

    /** I campi null indicano "non calcolabile": non vanno mai interpretati come zero. */
    public record VeicoloEconomia(
            Long veicoloId, String targa, String marca, String modello, String stato,
            boolean venduto, boolean inStock, int giorni,
            BigDecimal costoAcquisto, BigDecimal costiAccessori, BigDecimal costoTotale,
            BigDecimal totaleRicavi, BigDecimal altriRicavi, int numeroCosti, int numeroRicavi,
            BigDecimal prezzoVendita, LocalDate dataVendita,
            BigDecimal margineRealizzato, BigDecimal marginalita, BigDecimal roi,
            BigDecimal prezzoVetrina, BigDecimal margineAtteso, BigDecimal marginalitaAttesa, BigDecimal roiAtteso,
            BigDecimal costoImmobilizzo) {}

    /** ricavi, costi e margine comprendono solo le vendite con margine calcolabile. */
    public record Periodo(int vendute, int venditeSenzaMargine, BigDecimal ricavi, BigDecimal costi,
                          BigDecimal margine, BigDecimal marginalita) {}

    public record Totali(int veicoliInStock, BigDecimal capitaleImmobilizzato,
                         BigDecimal margineAtteso, int autoConPrezzoAtteso, Periodo realizzato) {}

    public record Anomalia(Long veicoloId, String targa, String codice, String messaggio) {}

    public record Riepilogo(List<VeicoloEconomia> veicoli, Totali totali, Map<String, Periodo> mesi,
                            Map<String, Periodo> trimestri, Map<String, Periodo> anni, List<Anomalia> anomalie) {}

    public record Simulazione(boolean acquistoRegistrato, BigDecimal costoTotale, BigDecimal margineLordo,
                              BigDecimal marginalita, BigDecimal roi) {}

    public record Combinato(BigDecimal costoTotale, BigDecimal ricavi, BigDecimal margineLordo,
                            BigDecimal marginalita, BigDecimal roi) {}
}
