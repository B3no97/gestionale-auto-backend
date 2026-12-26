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
        salvaRegistrazione(LocalDate.of(2026, 6, 3), "Fattura cliente A",
            clienteA, new BigDecimal("50.00"), BigDecimal.ZERO);
        salvaRegistrazione(LocalDate.of(2026, 6, 15), "Nota credito cliente A",
            clienteA, BigDecimal.ZERO, new BigDecimal("20.00"));
        salvaRegistrazione(LocalDate.of(2026, 6, 20), "Fattura cliente B",
            clienteB, new BigDecimal("30.00"), BigDecimal.ZERO);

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

        assertEquals(0, aperturaMastro.compareTo(new BigDecimal("170.00")));
        assertEquals(0, aperturaPartitari.compareTo(aperturaMastro));
        assertEquals(3, movimentiMastro.size());
        assertEquals(2, movimentiPartitarioA.size());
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
        AnagraficaAmministrativa anagrafica = new AnagraficaAmministrativa();
        anagrafica.setDenominazione(denominazione);
        anagrafica.setRuolo(AnagraficaAmministrativa.Ruolo.CLIENTE);
        return anagrafiche.saveAndFlush(anagrafica);
    }

    private void salvaRegistrazione(
            LocalDate data, String descrizione, AnagraficaAmministrativa anagrafica,
            BigDecimal dareCliente, BigDecimal avereCliente) {
        PrimaNota primaNota = new PrimaNota();
        primaNota.setDataRegistrazione(data);
        primaNota.setDescrizione(descrizione);
        primaNota.setOrigine(OriginePrimaNota.MANUALE);
        primaNota.setStato(StatoPrimaNota.CONTABILIZZATA);
        primaNota.setUtenteCreazione("integration-test");

        RigaPrimaNota rigaCliente = new RigaPrimaNota();
        rigaCliente.setNumeroRiga(1);
        rigaCliente.setConto(creditiClienti);
        rigaCliente.setContoCodiceSnapshot(creditiClienti.getCodice());
        rigaCliente.setContoDescrizioneSnapshot(creditiClienti.getDescrizione());
        rigaCliente.setAnagrafica(anagrafica);
        rigaCliente.setDescrizione(descrizione);
        rigaCliente.setDare(dareCliente);
        rigaCliente.setAvere(avereCliente);
        primaNota.aggiungiRiga(rigaCliente);

        RigaPrimaNota rigaContropartita = new RigaPrimaNota();
        rigaContropartita.setNumeroRiga(2);
        rigaContropartita.setConto(contropartita);
        rigaContropartita.setContoCodiceSnapshot(contropartita.getCodice());
        rigaContropartita.setContoDescrizioneSnapshot(contropartita.getDescrizione());
        rigaContropartita.setDescrizione(descrizione);
        rigaContropartita.setDare(avereCliente);
        rigaContropartita.setAvere(dareCliente);
        primaNota.aggiungiRiga(rigaContropartita);

        primaNote.save(primaNota);
    }
}
