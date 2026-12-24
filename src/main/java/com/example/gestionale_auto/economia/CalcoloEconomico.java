package com.example.gestionale_auto.economia;

import com.example.gestionale_auto.economia.Modello.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Unica fonte delle formule economiche.
 * <ul>
 *   <li>costo totale = acquisto + tutti gli altri movimenti di tipo Costo</li>
 *   <li>prezzo di vendita = ricavi "Vendita" e "Vendita con Permuta" datati entro oggi</li>
 *   <li>margine lordo = prezzo di vendita − costo totale (solo se l'acquisto è registrato)</li>
 *   <li>marginalità % = margine / prezzo di vendita; ROI % = margine / costo totale</li>
 *   <li>capitale immobilizzato = costo totale dei veicoli disponibili senza vendita conclusa</li>
 * </ul>
 */
public final class CalcoloEconomico {
    private CalcoloEconomico() {}

    public static final String VENDUTA = "Venduta";
    /** Tasso annuo (ipotesi già presente nel Report) per il costo del capitale fermo. */
    private static final BigDecimal TASSO_IMMOBILIZZO = new BigDecimal("0.05");
    private static final BigDecimal CENTO = BigDecimal.valueOf(100);

    public static boolean isVendita(boolean costo, String categoria) {
        String c = norm(categoria);
        return !costo && (c.equals("vendita") || c.equals("vendita con permuta"));
    }

    public static boolean isAcquisto(boolean costo, String categoria) {
        return costo && norm(categoria).equals("acquisto");
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }

    static BigDecimal soldi(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    /** Percentuale a due decimali; null se il denominatore non è positivo. */
    static BigDecimal percentuale(BigDecimal valore, BigDecimal base) {
        if (valore == null || base == null || base.signum() <= 0) return null;
        return valore.multiply(CENTO).divide(base, 2, RoundingMode.HALF_UP);
    }

    public static Riepilogo calcola(List<Veicolo> veicoli, List<Voce> voci, List<Annuncio> annunci, LocalDate oggi) {
        Map<Long, List<Voce>> perVeicolo = new HashMap<>();
        for (Voce v : voci) perVeicolo.computeIfAbsent(v.veicoloId(), k -> new ArrayList<>()).add(v);
        Map<Long, Annuncio> annuncio = new HashMap<>();
        for (Annuncio a : annunci) annuncio.put(a.veicoloId(), a);

        List<VeicoloEconomia> righe = new ArrayList<>();
        List<Anomalia> anomalie = new ArrayList<>();
        Set<Long> noti = new HashSet<>();
        Accumulo totale = new Accumulo();
        Map<String, Accumulo> mesi = new TreeMap<>(), trimestri = new TreeMap<>(), anni = new TreeMap<>();
        BigDecimal capitale = BigDecimal.ZERO, atteso = BigDecimal.ZERO;
        int inStock = 0, conAtteso = 0;

        for (Veicolo v : veicoli) {
            noti.add(v.id());
            Annuncio a = annuncio.get(v.id());
            VeicoloEconomia r = veicolo(v, perVeicolo.getOrDefault(v.id(), List.of()), a, oggi, anomalie);
            righe.add(r);

            if (r.inStock()) {
                inStock++;
                capitale = capitale.add(r.costoTotale());
                if (r.margineAtteso() != null && a.pubblicato()) {
                    atteso = atteso.add(r.margineAtteso());
                    conAtteso++;
                }
            }
            if (r.dataVendita() != null) {
                LocalDate d = r.dataVendita();
                totale.aggiungi(r);
                mesi.computeIfAbsent(String.format("%d-%02d", d.getYear(), d.getMonthValue()), k -> new Accumulo()).aggiungi(r);
                trimestri.computeIfAbsent(d.getYear() + "-Q" + ((d.getMonthValue() + 2) / 3), k -> new Accumulo()).aggiungi(r);
                anni.computeIfAbsent(String.valueOf(d.getYear()), k -> new Accumulo()).aggiungi(r);
            }
        }

        perVeicolo.forEach((id, lista) -> {
            if (!noti.contains(id)) anomalie.add(new Anomalia(id, null, "MOVIMENTI_ORFANI",
                    lista.size() + " movimenti collegati a un veicolo inesistente (esclusi dai totali)"));
        });

        return new Riepilogo(righe,
                new Totali(inStock, soldi(capitale), soldi(atteso), conAtteso, totale.periodo()),
                periodi(mesi), periodi(trimestri), periodi(anni), anomalie);
    }

    private static VeicoloEconomia veicolo(Veicolo v, List<Voce> voci, Annuncio annuncio, LocalDate oggi,
                                           List<Anomalia> anomalie) {
        BigDecimal acquisto = BigDecimal.ZERO, accessori = BigDecimal.ZERO;
        BigDecimal vendita = BigDecimal.ZERO, altri = BigDecimal.ZERO;
        int nAcquisti = 0, nVendite = 0, nCosti = 0, nRicavi = 0;
        boolean futura = false, negativo = false;
        LocalDate dataVendita = null;

        for (Voce m : voci) {
            BigDecimal importo = m.importo() == null ? BigDecimal.ZERO : m.importo();
            negativo |= importo.signum() < 0;
            if (m.costo()) {
                nCosti++;
                if (isAcquisto(true, m.categoria())) {
                    acquisto = acquisto.add(importo);
                    nAcquisti++;
                } else {
                    accessori = accessori.add(importo);
                }
                continue;
            }
            nRicavi++;
            if (!isVendita(false, m.categoria())) {
                altri = altri.add(importo);
            } else if (m.data() == null || m.data().isAfter(oggi)) {
                futura = true;
            } else {
                vendita = vendita.add(importo);
                nVendite++;
                if (dataVendita == null || m.data().isAfter(dataVendita)) dataVendita = m.data();
            }
        }

        BigDecimal costoTotale = acquisto.add(accessori);
        boolean conclusa = nVendite > 0;
        boolean venduto = conclusa || VENDUTA.equals(v.stato());
        boolean inStock = !venduto;
        boolean acquistoNoto = nAcquisti > 0;

        BigDecimal margine = conclusa && acquistoNoto ? vendita.subtract(costoTotale) : null;
        BigDecimal prezzoVetrina = annuncio == null ? null : annuncio.prezzo();
        BigDecimal atteso = inStock && acquistoNoto && prezzoVetrina != null && prezzoVetrina.signum() > 0
                ? prezzoVetrina.subtract(costoTotale) : null;

        LocalDate fine = conclusa ? dataVendita : oggi;
        int giorni = v.dataAcquisto() == null ? 0 : (int) ChronoUnit.DAYS.between(v.dataAcquisto(), fine);
        BigDecimal immobilizzo = inStock
                ? costoTotale.multiply(TASSO_IMMOBILIZZO).multiply(BigDecimal.valueOf(Math.max(giorni, 0)))
                        .divide(BigDecimal.valueOf(365), 2, RoundingMode.HALF_UP)
                : null;

        java.util.function.BiConsumer<String, String> segnala =
                (codice, testo) -> anomalie.add(new Anomalia(v.id(), v.targa(), codice, testo));
        if (!acquistoNoto) segnala.accept("ACQUISTO_MANCANTE", "Costo di acquisto non registrato: margine non calcolabile");
        else if (acquisto.signum() == 0) segnala.accept("ACQUISTO_ZERO", "Costo di acquisto pari a zero");
        if (nAcquisti > 1) segnala.accept("ACQUISTO_MULTIPLO", nAcquisti + " movimenti di acquisto: possibile doppio conteggio");
        if (nVendite > 1) segnala.accept("VENDITA_MULTIPLA", nVendite + " movimenti di vendita: possibile doppio conteggio");
        if (conclusa && !VENDUTA.equals(v.stato())) segnala.accept("STATO_INCOERENTE", "Vendita registrata ma veicolo ancora Disponibile");
        if (!conclusa && VENDUTA.equals(v.stato())) segnala.accept("VENDITA_MANCANTE", "Veicolo Venduta senza movimento di vendita");
        if (conclusa && vendita.signum() == 0) segnala.accept("PREZZO_ZERO", "Prezzo di vendita pari a zero");
        if (futura) segnala.accept("VENDITA_FUTURA", "Vendita con data futura: non ancora conteggiata");
        if (conclusa && v.dataAcquisto() != null && dataVendita.isBefore(v.dataAcquisto()))
            segnala.accept("DATE_INCOERENTI", "Data di vendita precedente all'acquisto");
        if (negativo) segnala.accept("IMPORTO_NEGATIVO", "Movimenti con importo negativo");

        return new VeicoloEconomia(v.id(), v.targa(), v.marca(), v.modello(), v.stato(), venduto, inStock,
                Math.max(giorni, 0),
                soldi(acquisto), soldi(accessori), soldi(costoTotale),
                soldi(vendita.add(altri)), soldi(altri), nCosti, nRicavi,
                conclusa ? soldi(vendita) : null, dataVendita,
                margine == null ? null : soldi(margine), percentuale(margine, vendita), percentuale(margine, costoTotale),
                prezzoVetrina, atteso == null ? null : soldi(atteso),
                percentuale(atteso, prezzoVetrina), percentuale(atteso, costoTotale),
                immobilizzo);
    }

    /**
     * Anteprima del margine. Il prezzo di acquisto indicato vale solo se non è già registrato;
     * le spese sono aggiuntive rispetto ai costi già presenti.
     */
    public static Simulazione simula(List<Voce> voci, BigDecimal prezzoAcquisto, BigDecimal spese, BigDecimal prezzoVendita) {
        boolean registrato = voci.stream().anyMatch(m -> isAcquisto(m.costo(), m.categoria()));
        BigDecimal costo = voci.stream().filter(Voce::costo).map(Voce::importo).reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean noto = registrato;
        if (!registrato && prezzoAcquisto != null && prezzoAcquisto.signum() > 0) {
            costo = costo.add(prezzoAcquisto);
            noto = true;
        }
        if (spese != null) costo = costo.add(spese);
        BigDecimal margine = noto && prezzoVendita != null && prezzoVendita.signum() > 0
                ? soldi(prezzoVendita.subtract(costo)) : null;
        return new Simulazione(registrato, soldi(costo), margine,
                percentuale(margine, prezzoVendita), percentuale(margine, costo));
    }

    /** Vista congiunta di una permuta: il margine esiste solo se entrambe le auto hanno un margine realizzato. */
    public static Combinato combina(VeicoloEconomia a, VeicoloEconomia b) {
        BigDecimal costo = a.costoTotale().add(b.costoTotale());
        BigDecimal ricavi = a.totaleRicavi().add(b.totaleRicavi());
        if (a.margineRealizzato() == null || b.margineRealizzato() == null)
            return new Combinato(costo, ricavi, null, null, null);
        BigDecimal margine = a.margineRealizzato().add(b.margineRealizzato());
        return new Combinato(costo, ricavi, margine,
                percentuale(margine, a.prezzoVendita().add(b.prezzoVendita())), percentuale(margine, costo));
    }

    private static Map<String, Periodo> periodi(Map<String, Accumulo> m) {
        Map<String, Periodo> out = new LinkedHashMap<>();
        m.forEach((k, v) -> out.put(k, v.periodo()));
        return out;
    }

    private static final class Accumulo {
        int vendute, senzaMargine;
        BigDecimal ricavi = BigDecimal.ZERO, costi = BigDecimal.ZERO;

        void aggiungi(VeicoloEconomia r) {
            vendute++;
            if (r.margineRealizzato() == null) {
                senzaMargine++;
                return;
            }
            ricavi = ricavi.add(r.prezzoVendita());
            costi = costi.add(r.costoTotale());
        }

        Periodo periodo() {
            BigDecimal margine = ricavi.subtract(costi);
            return new Periodo(vendute, senzaMargine, soldi(ricavi), soldi(costi), soldi(margine),
                    percentuale(margine, ricavi));
        }
    }
}
