package com.example.gestionale_auto.contabilita.simulazione;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class MargineGlobaleSimulatorTest {
    private final MargineGlobaleSimulator s=new MargineGlobaleSimulator();
    private MargineGlobaleSimulator.Conto c(String code,MargineGlobaleSimulator.Partitario p){return new MargineGlobaleSimulator.Conto(code,true,true,p);}
    private MargineGlobaleSimulator.Richiesta req(List<MargineGlobaleSimulator.Movimento> ms,String carry){
        var p=new MargineGlobaleSimulator.PianoConti(c("STOCK",MargineGlobaleSimulator.Partitario.NESSUNO),c("FORN",MargineGlobaleSimulator.Partitario.FORNITORE),c("CLI",MargineGlobaleSimulator.Partitario.CLIENTE),c("RIC",MargineGlobaleSimulator.Partitario.NESSUNO),c("IVA",MargineGlobaleSimulator.Partitario.NESSUNO),c("RIP",MargineGlobaleSimulator.Partitario.NESSUNO),c("ACC",MargineGlobaleSimulator.Partitario.NESSUNO),c("COSTI",MargineGlobaleSimulator.Partitario.NESSUNO));
        return new MargineGlobaleSimulator.Richiesta(2026,1,LocalDate.of(2026,1,1),LocalDate.of(2026,3,31),new BigDecimal(carry),true,p,ms);
    }
    private MargineGlobaleSimulator.FonteImporto source(MargineGlobaleSimulator.TipoMovimento t){
        return t==MargineGlobaleSimulator.TipoMovimento.SPESA_VEICOLO ? MargineGlobaleSimulator.FonteImporto.TOTALE_SPESA_LORDA :
            (t==MargineGlobaleSimulator.TipoMovimento.ACQUISTO_AUTO||t==MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO) ?
            MargineGlobaleSimulator.FonteImporto.TOTALE_DOCUMENTO_LORDO : MargineGlobaleSimulator.FonteImporto.IMPORTO_NOTA_LORDO;
    }
    private BigDecimal rate(MargineGlobaleSimulator.TipoMovimento t){return t==MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO||t==MargineGlobaleSimulator.TipoMovimento.NOTA_CREDITO_VENDITA||t==MargineGlobaleSimulator.TipoMovimento.NOTA_DEBITO_VENDITA?new BigDecimal("22"):null;}
    private String origin(MargineGlobaleSimulator.TipoMovimento t){return t==MargineGlobaleSimulator.TipoMovimento.NOTA_CREDITO_ACQUISTO||t==MargineGlobaleSimulator.TipoMovimento.NOTA_DEBITO_ACQUISTO||t==MargineGlobaleSimulator.TipoMovimento.NOTA_CREDITO_VENDITA||t==MargineGlobaleSimulator.TipoMovimento.NOTA_DEBITO_VENDITA?"DOC-ORIGINE":null;}
    private MargineGlobaleSimulator.Movimento m(String id,MargineGlobaleSimulator.TipoMovimento t,String amount){return new MargineGlobaleSimulator.Movimento(id,LocalDate.of(2026,2,1),t,source(t),new BigDecimal(amount),rate(t),"AUTO-"+id,origin(t),"PART-"+id,null,false);}
    @Test void trimestrePositivo(){var r=s.simula(req(List.of(m("a",MargineGlobaleSimulator.TipoMovimento.ACQUISTO_AUTO,"10000"),m("v",MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO,"15000")),"0"));assertFalse(r.bloccato());assertEquals(new BigDecimal("5000.00"),r.marginePeriodo());assertEquals(new BigDecimal("901.64"),r.ivaSuMargine());assertEquals(new BigDecimal("4098.36"),r.imponibileMargine());assertEquals(r.totaleDare(),r.totaleAvere());assertTrue(r.causaliProposte().stream().noneMatch(MargineGlobaleSimulator.CausaleBozza::autocontabilizza));}
    @Test void margineNegativoRiportato(){var r=s.simula(req(List.of(m("a",MargineGlobaleSimulator.TipoMovimento.ACQUISTO_AUTO,"12000"),m("v",MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO,"10000")),"0"));assertEquals(new BigDecimal("2000.00"),r.riportoNegativoFinale());assertEquals(new BigDecimal("0.00"),r.ivaSuMargine());}
    @Test void riportoCompensaTrimestrePositivo(){var r=s.simula(req(List.of(m("a",MargineGlobaleSimulator.TipoMovimento.ACQUISTO_AUTO,"10000"),m("v",MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO,"15000")),"3000"));assertEquals(new BigDecimal("2000.00"),r.margineCompensato());assertEquals(new BigDecimal("360.66"),r.ivaSuMargine());}
    @Test void acquistiSenzaVendite(){var r=s.simula(req(List.of(m("a",MargineGlobaleSimulator.TipoMovimento.ACQUISTO_AUTO,"9000")),"0"));assertEquals(new BigDecimal("9000.00"),r.riportoNegativoFinale());}
    @Test void venditeSenzaAcquisti(){var r=s.simula(req(List.of(m("v",MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO,"12200")),"0"));assertEquals(new BigDecimal("2200.00"),r.ivaSuMargine());}
    @Test void ripartisceMargineTraAliquoteDelleVendite() {
        var v22=new MargineGlobaleSimulator.Movimento("v22",LocalDate.of(2026,2,1),MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO,
            MargineGlobaleSimulator.FonteImporto.TOTALE_DOCUMENTO_LORDO,new BigDecimal("10000"),new BigDecimal("22"),"AUTO-22",null,"CLI-22",null,false);
        var v10=new MargineGlobaleSimulator.Movimento("v10",LocalDate.of(2026,2,2),MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO,
            MargineGlobaleSimulator.FonteImporto.TOTALE_DOCUMENTO_LORDO,new BigDecimal("10000"),new BigDecimal("10"),"AUTO-10",null,"CLI-10",null,false);
        var r=s.simula(req(List.of(v22,v10),"0"));
        assertFalse(r.bloccato());
        assertEquals(2,r.ripartizioniIva().size());
        assertEquals(new BigDecimal("2712.37"),r.ivaSuMargine());
        assertEquals(r.totaleDare(),r.totaleAvere());
    }
    @Test void speseAmmesseEEscluse(){var ms=new ArrayList<MargineGlobaleSimulator.Movimento>();ms.add(m("v",MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO,"15000"));ms.add(new MargineGlobaleSimulator.Movimento("r",LocalDate.of(2026,2,2),MargineGlobaleSimulator.TipoMovimento.SPESA_VEICOLO,MargineGlobaleSimulator.FonteImporto.TOTALE_SPESA_LORDA,new BigDecimal("1000"),null,"AUTO-r",null,"SUP-r",MargineGlobaleSimulator.TipoSpesa.RIPARAZIONE,true));ms.add(new MargineGlobaleSimulator.Movimento("x",LocalDate.of(2026,2,3),MargineGlobaleSimulator.TipoMovimento.SPESA_VEICOLO,MargineGlobaleSimulator.FonteImporto.TOTALE_SPESA_LORDA,new BigDecimal("500"),null,"AUTO-x",null,"SUP-x",MargineGlobaleSimulator.TipoSpesa.ALTRA,false));var r=s.simula(req(ms,"0"));assertEquals(new BigDecimal("14000.00"),r.marginePeriodo());assertEquals(new BigDecimal("1000.00"),r.speseAmmesse());assertEquals(new BigDecimal("500.00"),r.speseEscluse());}
    @Test void notaCreditoVenditaRiduceMargine(){var r=s.simula(req(List.of(m("a",MargineGlobaleSimulator.TipoMovimento.ACQUISTO_AUTO,"10000"),m("v",MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO,"15000"),m("nc",MargineGlobaleSimulator.TipoMovimento.NOTA_CREDITO_VENDITA,"1000")),"0"));assertEquals(new BigDecimal("4000.00"),r.marginePeriodo());}
    @Test void noteCreditoEDebitoSuAcquistiEVenditeRettificanoIlTrimestre() {
        var r=s.simula(req(List.of(
            m("a",MargineGlobaleSimulator.TipoMovimento.ACQUISTO_AUTO,"10000"),
            m("nc-a",MargineGlobaleSimulator.TipoMovimento.NOTA_CREDITO_ACQUISTO,"1000"),
            m("nd-a",MargineGlobaleSimulator.TipoMovimento.NOTA_DEBITO_ACQUISTO,"500"),
            m("v",MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO,"15000"),
            m("nc-v",MargineGlobaleSimulator.TipoMovimento.NOTA_CREDITO_VENDITA,"1000"),
            m("nd-v",MargineGlobaleSimulator.TipoMovimento.NOTA_DEBITO_VENDITA,"500")
        ),"0"));
        assertFalse(r.bloccato());
        assertEquals(new BigDecimal("5000.00"),r.marginePeriodo());
    }
    @Test void duplicatiBloccanoESvuotanoScritture(){var x=m("a",MargineGlobaleSimulator.TipoMovimento.ACQUISTO_AUTO,"1000");var r=s.simula(req(List.of(x,x),"0"));assertTrue(r.bloccato());assertTrue(r.righe().isEmpty());assertTrue(r.anomalie().stream().anyMatch(a->a.codice().equals("DUPLICATO")));}
    @Test void fonteImportoIncoerenteBlocca() {
        var p=req(List.of(m("v",MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO,"1000")),"0");
        var bad=new MargineGlobaleSimulator.Movimento("v",LocalDate.of(2026,2,1),MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO,
            MargineGlobaleSimulator.FonteImporto.TOTALE_SPESA_LORDA,new BigDecimal("1000"),new BigDecimal("22"),"AUTO-v",null,"PART-v",null,false);
        var r=s.simula(req(List.of(bad),"0"));
        assertTrue(r.bloccato());
        assertTrue(r.anomalie().stream().anyMatch(a->a.codice().equals("FONTE_IMPORTO_INCOERENTE")));
    }
    @Test void notaSenzaDocumentoOrigineBlocca() {
        var bad=new MargineGlobaleSimulator.Movimento("nc",LocalDate.of(2026,2,1),MargineGlobaleSimulator.TipoMovimento.NOTA_CREDITO_VENDITA,
            MargineGlobaleSimulator.FonteImporto.IMPORTO_NOTA_LORDO,new BigDecimal("100"),new BigDecimal("22"),"AUTO-nc",null,"CLI-nc",null,false);
        var r=s.simula(req(List.of(bad,m("v",MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO,"1000")),"0"));
        assertTrue(r.bloccato());
        assertTrue(r.anomalie().stream().anyMatch(a->a.codice().equals("DOCUMENTO_ORIGINE_MANCANTE")));
    }
    @Test void importoConTreDecimaliBlocca() {
        var bad=new MargineGlobaleSimulator.Movimento("v",LocalDate.of(2026,2,1),MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO,
            MargineGlobaleSimulator.FonteImporto.TOTALE_DOCUMENTO_LORDO,new BigDecimal("1000.001"),new BigDecimal("22"),"AUTO-v",null,"CLI-v",null,false);
        var r=s.simula(req(List.of(bad),"0"));
        assertTrue(r.bloccato());
        assertTrue(r.anomalie().stream().anyMatch(a->a.codice().equals("IMPORTO_NON_VALIDO")));
    }
    @Test void contoMancanteVieneSegnalatoSenzaEccezioni() {
        var q=req(List.of(m("v",MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO,"1000")),"0");
        var incomplete=new MargineGlobaleSimulator.PianoConti(null,q.pianoConti().fornitori(),q.pianoConti().clienti(),
            q.pianoConti().ricaviMargine(),q.pianoConti().ivaMargine(),q.pianoConti().costiRiparazione(),
            q.pianoConti().costiAccessori(),q.pianoConti().altriCosti());
        var bad=new MargineGlobaleSimulator.Richiesta(q.anno(),q.trimestre(),q.dataInizio(),q.dataFine(),
            q.riportoNegativoIniziale(),true,incomplete,q.movimenti());
        var r=s.simula(bad);
        assertTrue(r.bloccato());
        assertTrue(r.anomalie().stream().anyMatch(a->a.codice().equals("CONTO_MANCANTE")));
    }
    @Test void partitarioErratoBlocca() {
        var q=req(List.of(m("v",MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO,"1000")),"0");
        var wrong=new MargineGlobaleSimulator.PianoConti(q.pianoConti().stockMargine(),
            c("FORN",MargineGlobaleSimulator.Partitario.CLIENTE),q.pianoConti().clienti(),q.pianoConti().ricaviMargine(),
            q.pianoConti().ivaMargine(),q.pianoConti().costiRiparazione(),q.pianoConti().costiAccessori(),q.pianoConti().altriCosti());
        var bad=new MargineGlobaleSimulator.Richiesta(q.anno(),q.trimestre(),q.dataInizio(),q.dataFine(),q.riportoNegativoIniziale(),true,wrong,q.movimenti());
        var r=s.simula(bad);
        assertTrue(r.bloccato());
        assertTrue(r.anomalie().stream().anyMatch(a->a.codice().equals("PARTITARIO_INCOERENTE")));
    }
    @Test void periodoChiusoBlocca(){var q=req(List.of(m("v",MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO,"1000")),"0");var closed=new MargineGlobaleSimulator.Richiesta(q.anno(),q.trimestre(),q.dataInizio(),q.dataFine(),q.riportoNegativoIniziale(),false,q.pianoConti(),q.movimenti());assertTrue(s.simula(closed).bloccato());}
    @Test void batch50SinteticoQuadratoESenzaPersistenza(){var ms=new ArrayList<MargineGlobaleSimulator.Movimento>();for(int i=0;i<25;i++)ms.add(m("a"+i,MargineGlobaleSimulator.TipoMovimento.ACQUISTO_AUTO,"100"));for(int i=0;i<25;i++)ms.add(m("v"+i,MargineGlobaleSimulator.TipoMovimento.VENDITA_AUTO,"150"));var r=s.simula(req(ms,"0"));assertFalse(r.bloccato());assertEquals(new BigDecimal("1250.00"),r.marginePeriodo());assertEquals(r.totaleDare(),r.totaleAvere());assertEquals(102,r.righe().size());}
}
