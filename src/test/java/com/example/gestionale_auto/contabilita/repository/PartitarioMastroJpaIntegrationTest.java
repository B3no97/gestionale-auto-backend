package com.example.gestionale_auto.contabilita.repository;

import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.repository.AnagraficaAmministrativaRepository;
import com.example.gestionale_auto.contabilita.model.ClasseConto;
import com.example.gestionale_auto.contabilita.model.ContoContabile;
import com.example.gestionale_auto.contabilita.model.OriginePrimaNota;
import com.example.gestionale_auto.contabilita.model.PrimaNota;
import com.example.gestionale_auto.contabilita.model.RigaPrimaNota;
import com.example.gestionale_auto.contabilita.model.StatoPrimaNota;
import com.example.gestionale_auto.contabilita.model.TipoPartitarioConto;
import com.example.gestionale_auto.contabilita.service.PartitarioContabileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DataJpaTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:partitario-mastro;MODE=MySQL;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS gestionale_auto",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
    "spring.jpa.properties.hibernate.default_schema=gestionale_auto"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class PartitarioMastroJpaIntegrationTest {
    private static final LocalDate DAL = LocalDate.of(2026, 6, 1);
    private static final LocalDate AL = LocalDate.of(2026, 6, 30);

    @Autowired private RigaPrimaNotaRepository righe;
    @Autowired private PrimaNotaRepository primaNote;
    @Autowired private ContoContabileRepository conti;
    @Autowired private AnagraficaAmministrativaRepository anagrafiche;

    private ContoContabile creditiClienti;
    private ContoContabile contropartita;
    private AnagraficaAmministrativa clienteA;
    private AnagraficaAmministrativa clienteB;

    @BeforeEach
    void preparaDatiFittizi() {
        creditiClienti = salvaConto("110", "Crediti verso clienti", ClasseConto.ATTIVITA,
            TipoPartitarioConto.CLIENTE);
        contropartita = salvaConto("300", "Contropartite", ClasseConto.PASSIVITA,
            TipoPartitarioConto.NESSUNO);
        clienteA = salvaAnagrafica("Cliente A");
        clienteB = salvaAnagrafica("Cliente B");

        salvaRegistrazione(LocalDate.of(2026, 5, 5), "Apertura cliente A",
            clienteA, new BigDecimal("100.00"), BigDecimal.ZERO);
        salvaRegistrazione(LocalDate.of(2026, 5, 15), "Apertura cliente B",
            clienteB, new BigDecimal("70.00"), BigDecimal.ZERO);
        PrimaNota fatturaClienteA = salvaRegistrazione(LocalDate.of(2026, 6, 3), "Fattura cliente A",
            clienteA, new BigDecimal("50.00"), BigDecimal.ZERO);
        // Snapshot storici diversi non devono frammentare lo stesso conto nel bilancio.
        fatturaClienteA.getRighe().get(0).setContoCodiceSnapshot("110-LEGACY");
        fatturaClienteA.getRighe().get(0).setContoDescrizioneSnapshot("Crediti clienti (descrizione storica)");
        primaNote.save(fatturaClienteA);
        salvaRegistrazione(LocalDate.of(2026, 6, 15), "Nota credito cliente A",
            clienteA, BigDecimal.ZERO, new BigDecimal("20.00"));
        salvaRegistrazione(LocalDate.of(2026, 6, 20), "Fattura cliente B",
            clienteB, new BigDecimal("30.00"), BigDecimal.ZERO);

        // Una scrittura stornata resta nel libro; la sua scrittura inversa
        // contabilizzata la neutralizza dalla data effettiva dello storno.
        PrimaNota originaleStornata = salvaRegistrazione(LocalDate.of(2026, 5, 20),
            "Fattura poi stornata", clienteA, new BigDecimal("40.00"), BigDecimal.ZERO,
            StatoPrimaNota.STORNATA, null);
        PrimaNota scritturaStorno = salvaRegistrazione(LocalDate.of(2026, 6, 10),
            "Storno fattura", clienteA, BigDecimal.ZERO, new BigDecimal("40.00"),
            StatoPrimaNota.CONTABILIZZATA, originaleStornata);
        originaleStornata.setStorno(scritturaStorno);

        // Bozze e registrazioni annullate non devono concorrere a mastro,
        // partitario e bilancio di verifica.
        salvaRegistrazione(LocalDate.of(2026, 6, 12), "Bozza esclusa",
            clienteA, new BigDecimal("900.00"), BigDecimal.ZERO, StatoPrimaNota.BOZZA, null);
        salvaRegistrazione(LocalDate.of(2026, 6, 13), "Annullata esclusa",
            clienteA, new BigDecimal("800.00"), BigDecimal.ZERO, StatoPrimaNota.ANNULLATA, null);

        primaNote.flush();
    }

    @Test
    void queryMastroEPartitariRiconcilianoSaldiInizialiEMovimenti() {
        BigDecimal aperturaMastro = righe.saldoAperturaConto(creditiClienti.getId(), DAL);
        List<RigaPrimaNota> movimentiMastro = righe.findMovimentiConto(
            creditiClienti.getId(), DAL, AL);

        BigDecimal aperturaPartitari = righe.saldoAperturaAnagrafica(
            clienteA.getId(), TipoPartitarioConto.CLIENTE, DAL)
            .add(righe.saldoAperturaAnagrafica(
                clienteB.getId(), TipoPartitarioConto.CLIENTE, DAL));
        List<RigaPrimaNota> movimentiPartitarioA = righe.findMovimentiAnagrafica(
            clienteA.getId(), TipoPartitarioConto.CLIENTE, DAL, AL);
        List<RigaPrimaNota> movimentiPartitarioB = righe.findMovimentiAnagrafica(
            clienteB.getId(), TipoPartitarioConto.CLIENTE, DAL, AL);

        BigDecimal movimentiMastroNetti = netto(movimentiMastro);
        BigDecimal movimentiPartitariNetti = netto(movimentiPartitarioA)
            .add(netto(movimentiPartitarioB));

        assertEquals(0, aperturaMastro.compareTo(new BigDecimal("210.00")));
        assertEquals(0, aperturaPartitari.compareTo(aperturaMastro));
        assertEquals(4, movimentiMastro.size());
        assertEquals(3, movimentiPartitarioA.size());
        assertEquals(1, movimentiPartitarioB.size());
        assertEquals(0, movimentiPartitariNetti.compareTo(movimentiMastroNetti));
        assertEquals(0, aperturaMastro.add(movimentiMastroNetti)
            .compareTo(new BigDecimal("230.00")));

        PartitarioContabileService service = new PartitarioContabileService(anagrafiche, righe);
        var partitarioA = service.partitario(
            TipoPartitarioConto.CLIENTE, clienteA.getId(), DAL, AL);
        var partitarioB = service.partitario(
            TipoPartitarioConto.CLIENTE, clienteB.getId(), DAL, AL);
        BigDecimal saldoFinaleA = partitarioA.get(partitarioA.size() - 1).saldoProgressivo();
        BigDecimal saldoFinaleB = partitarioB.get(partitarioB.size() - 1).saldoProgressivo();

        assertEquals(0, saldoFinaleA.compareTo(new BigDecimal("130.00")));
        assertEquals(0, saldoFinaleB.compareTo(new BigDecimal("100.00")));
        assertEquals(0, saldoFinaleA.add(saldoFinaleB)
            .compareTo(aperturaMastro.add(movimentiMastroNetti)));

        List<BilancioVerificaAggregatoProjection> righeBilancioCompleto =
            righe.bilancioVerificaCompleto(DAL, AL);
        assertEquals(1, righeBilancioCompleto.stream()
            .filter(r -> r.getContoId().equals(creditiClienti.getId())).count());
        var bilancio = righeBilancioCompleto.stream()
            .filter(r -> r.getContoId().equals(creditiClienti.getId()))
            .findFirst().orElseThrow();
        assertEquals(0, bilancio.getAperturaDare().compareTo(new BigDecimal("210.00")));
        assertEquals(0, bilancio.getMovimentiDare().compareTo(new BigDecimal("80.00")));
        assertEquals(0, bilancio.getMovimentiAvere().compareTo(new BigDecimal("60.00")));
        BigDecimal saldoFinaleBilancio = bilancio.getAperturaDare()
            .subtract(bilancio.getAperturaAvere())
            .add(bilancio.getMovimentiDare())
            .subtract(bilancio.getMovimentiAvere());
        assertEquals(0, saldoFinaleBilancio.compareTo(new BigDecimal("230.00")));
    }

    @Test
    void bilancioVerificaSempliceQuadraDareEAvereEdEscludeBozzeEAnnullate() {
        List<com.example.gestionale_auto.contabilita.dto.BilancioVerificaRigaResponse> bilancio =
            righe.bilancioVerifica(DAL, AL);

        BigDecimal totaleDare = bilancio.stream()
            .map(r -> r.totaleDare())
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totaleAvere = bilancio.stream()
            .map(r -> r.totaleAvere())
            .reduce(BigDecimal.ZERO, BigDecimal::add);

        assertEquals(0, totaleDare.compareTo(totaleAvere));
        assertEquals(0, totaleDare.compareTo(new BigDecimal("140.00")));
        assertEquals(0, totaleAvere.compareTo(new BigDecimal("140.00")));
        assertEquals(1, bilancio.stream()
            .filter(r -> r.contoId().equals(creditiClienti.getId())).count());
    }

    @Test
    void partitarioFornitoriRiconciliaMastroConSaldiProgressiviEdEscludeBozzeEAnnullate() {
        ContoContabile debitiFornitori = salvaConto("400", "Debiti verso fornitori",
            ClasseConto.PASSIVITA, TipoPartitarioConto.FORNITORE);
        ContoContabile contropartitaFornitori = salvaConto("120", "Banca fornitori",
            ClasseConto.ATTIVITA, TipoPartitarioConto.NESSUNO);
        AnagraficaAmministrativa fornitore = salvaAnagrafica(
            "Fornitore A", AnagraficaAmministrativa.Ruolo.FORNITORE);

        salvaRegistrazioneSuConti(LocalDate.of(2026, 5, 10), "Apertura fornitore",
            fornitore, debitiFornitori, contropartitaFornitori,
            BigDecimal.ZERO, new BigDecimal("120.00"), StatoPrimaNota.CONTABILIZZATA);
        salvaRegistrazioneSuConti(LocalDate.of(2026, 6, 5), "Fattura fornitore",
            fornitore, debitiFornitori, contropartitaFornitori,
            BigDecimal.ZERO, new BigDecimal("50.00"), StatoPrimaNota.CONTABILIZZATA);
        salvaRegistrazioneSuConti(LocalDate.of(2026, 6, 18), "Pagamento fornitore",
            fornitore, debitiFornitori, contropartitaFornitori,
            new BigDecimal("30.00"), BigDecimal.ZERO, StatoPrimaNota.CONTABILIZZATA);
        salvaRegistrazioneSuConti(LocalDate.of(2026, 6, 20), "Bozza fornitore esclusa",
            fornitore, debitiFornitori, contropartitaFornitori,
            BigDecimal.ZERO, new BigDecimal("500.00"), StatoPrimaNota.BOZZA);
        salvaRegistrazioneSuConti(LocalDate.of(2026, 6, 21), "Annullata fornitore esclusa",
            fornitore, debitiFornitori, contropartitaFornitori,
            BigDecimal.ZERO, new BigDecimal("600.00"), StatoPrimaNota.ANNULLATA);
        primaNote.flush();

        BigDecimal aperturaMastro = righe.saldoAperturaConto(debitiFornitori.getId(), DAL);
        BigDecimal aperturaPartitario = righe.saldoAperturaAnagrafica(
            fornitore.getId(), TipoPartitarioConto.FORNITORE, DAL);
        List<RigaPrimaNota> movimentiMastro = righe.findMovimentiConto(
            debitiFornitori.getId(), DAL, AL);
        List<RigaPrimaNota> movimentiPartitario = righe.findMovimentiAnagrafica(
            fornitore.getId(), TipoPartitarioConto.FORNITORE, DAL, AL);

        assertEquals(0, aperturaMastro.compareTo(new BigDecimal("-120.00")));
        assertEquals(0, aperturaPartitario.compareTo(aperturaMastro));
        assertEquals(2, movimentiMastro.size());
        assertEquals(2, movimentiPartitario.size());
        assertEquals(0, netto(movimentiMastro).compareTo(new BigDecimal("-20.00")));
        assertEquals(0, netto(movimentiPartitario).compareTo(netto(movimentiMastro)));

        PartitarioContabileService service = new PartitarioContabileService(anagrafiche, righe);
        var partitario = service.partitario(
            TipoPartitarioConto.FORNITORE, fornitore.getId(), DAL, AL);
        assertEquals(3, partitario.size());
        assertEquals(0, partitario.get(0).saldoProgressivo()
            .compareTo(new BigDecimal("-120.00")));
        assertEquals(0, partitario.get(partitario.size() - 1).saldoProgressivo()
            .compareTo(new BigDecimal("-140.00")));
        assertEquals(0, aperturaMastro.add(netto(movimentiMastro))
            .compareTo(new BigDecimal("-140.00")));

        var rigaBilancio = righe.bilancioVerificaCompleto(DAL, AL).stream()
            .filter(r -> r.getContoId().equals(debitiFornitori.getId()))
            .findFirst().orElseThrow();
        assertEquals(0, rigaBilancio.getAperturaAvere().compareTo(new BigDecimal("120.00")));
        assertEquals(0, rigaBilancio.getMovimentiDare().compareTo(new BigDecimal("30.00")));
        assertEquals(0, rigaBilancio.getMovimentiAvere().compareTo(new BigDecimal("50.00")));
        BigDecimal saldoBilancioFornitore = rigaBilancio.getAperturaDare()
            .subtract(rigaBilancio.getAperturaAvere())
            .add(rigaBilancio.getMovimentiDare())
            .subtract(rigaBilancio.getMovimentiAvere());
        assertEquals(0, saldoBilancioFornitore.compareTo(new BigDecimal("-140.00")));
    }

    private BigDecimal netto(List<RigaPrimaNota> righe) {
        return righe.stream()
            .map(r -> valore(r.getDare()).subtract(valore(r.getAvere())))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal valore(BigDecimal valore) {
        return valore == null ? BigDecimal.ZERO : valore;
    }

    private ContoContabile salvaConto(
            String codice, String descrizione, ClasseConto classe, TipoPartitarioConto tipo) {
        ContoContabile conto = new ContoContabile();
        conto.setCodice(codice);
        conto.setDescrizione(descrizione);
        conto.setClasse(classe);
        conto.setTipoPartitario(tipo);
        conto.setAttivo(true);
        conto.setMovimentabile(true);
        return conti.saveAndFlush(conto);
    }

    private AnagraficaAmministrativa salvaAnagrafica(String denominazione) {
        return salvaAnagrafica(denominazione, AnagraficaAmministrativa.Ruolo.CLIENTE);
    }

    private AnagraficaAmministrativa salvaAnagrafica(
            String denominazione, AnagraficaAmministrativa.Ruolo ruolo) {
        AnagraficaAmministrativa anagrafica = new AnagraficaAmministrativa();
        anagrafica.setDenominazione(denominazione);
        anagrafica.setRuolo(ruolo);
        return anagrafiche.saveAndFlush(anagrafica);
    }

    private PrimaNota salvaRegistrazione(
            LocalDate data, String descrizione, AnagraficaAmministrativa anagrafica,
            BigDecimal dareCliente, BigDecimal avereCliente) {
        return salvaRegistrazione(data, descrizione, anagrafica, dareCliente, avereCliente,
            StatoPrimaNota.CONTABILIZZATA, null);
    }

    private PrimaNota salvaRegistrazione(
            LocalDate data, String descrizione, AnagraficaAmministrativa anagrafica,
            BigDecimal dareCliente, BigDecimal avereCliente, StatoPrimaNota stato, PrimaNota stornoDi) {
        PrimaNota primaNota = new PrimaNota();
        primaNota.setDataRegistrazione(data);
        primaNota.setDescrizione(descrizione);
        primaNota.setOrigine(OriginePrimaNota.MANUALE);
        primaNota.setStato(stato);
        primaNota.setStornoDi(stornoDi);
        primaNota.setUtenteCreazione("integration-test");

        return salvaRegistrazioneSuConti(data, descrizione, anagrafica, creditiClienti,
            contropartita, dareCliente, avereCliente, stato, stornoDi);
    }

    private PrimaNota salvaRegistrazioneSuConti(
            LocalDate data, String descrizione, AnagraficaAmministrativa anagrafica,
            ContoContabile contoPartitario, ContoContabile contoContropartita,
            BigDecimal darePartitario, BigDecimal averePartitario, StatoPrimaNota stato) {
        return salvaRegistrazioneSuConti(data, descrizione, anagrafica, contoPartitario,
            contoContropartita, darePartitario, averePartitario, stato, null);
    }

    private PrimaNota salvaRegistrazioneSuConti(
            LocalDate data, String descrizione, AnagraficaAmministrativa anagrafica,
            ContoContabile contoPartitario, ContoContabile contoContropartita,
            BigDecimal darePartitario, BigDecimal averePartitario, StatoPrimaNota stato,
            PrimaNota stornoDi) {
        PrimaNota primaNota = new PrimaNota();
        primaNota.setDataRegistrazione(data);
        primaNota.setDescrizione(descrizione);
        primaNota.setOrigine(OriginePrimaNota.MANUALE);
        primaNota.setStato(stato);
        primaNota.setStornoDi(stornoDi);
        primaNota.setUtenteCreazione("integration-test");

        RigaPrimaNota rigaPartitario = new RigaPrimaNota();
        rigaPartitario.setNumeroRiga(1);
        rigaPartitario.setConto(contoPartitario);
        rigaPartitario.setContoCodiceSnapshot(contoPartitario.getCodice());
        rigaPartitario.setContoDescrizioneSnapshot(contoPartitario.getDescrizione());
        rigaPartitario.setAnagrafica(anagrafica);
        rigaPartitario.setDescrizione(descrizione);
        rigaPartitario.setDare(darePartitario);
        rigaPartitario.setAvere(averePartitario);
        primaNota.aggiungiRiga(rigaPartitario);

        RigaPrimaNota rigaContropartita = new RigaPrimaNota();
        rigaContropartita.setNumeroRiga(2);
        rigaContropartita.setConto(contoContropartita);
        rigaContropartita.setContoCodiceSnapshot(contoContropartita.getCodice());
        rigaContropartita.setContoDescrizioneSnapshot(contoContropartita.getDescrizione());
        rigaContropartita.setDescrizione(descrizione);
        rigaContropartita.setDare(averePartitario);
        rigaContropartita.setAvere(darePartitario);
        primaNota.aggiungiRiga(rigaContropartita);

        return primaNote.save(primaNota);
    }
}
