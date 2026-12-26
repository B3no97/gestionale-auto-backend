package com.example.gestionale_auto.contabilita.simulazione;

import org.springframework.stereotype.Service;
import java.math.*;
import java.time.LocalDate;
import java.util.*;

/** Motore stateless: nessun repository/entity/transazione e nessuna persistenza. */
@Service
public class MargineGlobaleSimulator {
    private static final BigDecimal ZERO = new BigDecimal("0.00");
    public enum TipoMovimento { ACQUISTO_AUTO, VENDITA_AUTO, SPESA_VEICOLO, NOTA_CREDITO_ACQUISTO, NOTA_DEBITO_ACQUISTO, NOTA_CREDITO_VENDITA, NOTA_DEBITO_VENDITA }
    public enum TipoSpesa { RIPARAZIONE, ACCESSORIA, ALTRA }
    public enum FonteImporto { TOTALE_DOCUMENTO_LORDO, TOTALE_SPESA_LORDA, IMPORTO_NOTA_LORDO }
    public enum Partitario { NESSUNO, CLIENTE, FORNITORE }
    public record Conto(String codice, boolean attivo, boolean movimentabile, Partitario partitario) {}
    public record PianoConti(Conto stockMargine, Conto fornitori, Conto clienti, Conto ricaviMargine, Conto ivaMargine, Conto costiRiparazione, Conto costiAccessori, Conto altriCosti) {}
    public record Movimento(String id, LocalDate data, TipoMovimento tipo, FonteImporto fonteImporto, BigDecimal importoLordo, BigDecimal aliquotaIva, String veicoloId, String documentoOrigineId, String controparteId, TipoSpesa tipoSpesa, boolean spesaAmmessaAlMargine) {}
    public record Richiesta(int anno, int trimestre, LocalDate dataInizio, LocalDate dataFine, BigDecimal riportoNegativoIniziale, boolean periodoAperto, PianoConti pianoConti, List<Movimento> movimenti) {}
    public record RigaSimulata(String conto, String descrizione, BigDecimal dare, BigDecimal avere, String controparteId) {}
    public record CausaleBozza(String codice, String descrizione, String tipoDocumento, List<String> righe, boolean autocontabilizza, String nota) {}
    public record Anomalia(String codice, String livello, String riferimento, String messaggio) {}
    public record RipartizioneIva(BigDecimal aliquota, BigDecimal corrispettivi, BigDecimal margineLordo, BigDecimal imponibile, BigDecimal imposta) {}
    public record Risultato(boolean bloccato, String stato, int anno, int trimestre, BigDecimal venditeLorde, BigDecimal acquistiVeicoli, BigDecimal speseAmmesse, BigDecimal speseEscluse, BigDecimal marginePeriodo, BigDecimal riportoIniziale, BigDecimal margineCompensato, BigDecimal riportoNegativoFinale, BigDecimal imponibileMargine, BigDecimal ivaSuMargine, BigDecimal totaleDare, BigDecimal totaleAvere, List<RigaSimulata> righe, List<Anomalia> anomalie, List<CausaleBozza> causaliProposte, List<RipartizioneIva> ripartizioniIva, String avvertenza) {}

    public Risultato simula(Richiesta r) {
        List<Anomalia> a = new ArrayList<>(); List<RigaSimulata> rows = new ArrayList<>();
        if (r == null) { a.add(err("RICHIESTA_ASSENTE", null, "Richiesta assente.")); return empty(a); }
        LocalDate start = r.anno() >= 1900 && r.anno() <= 9999 && r.trimestre() >= 1 && r.trimestre() <= 4 ? LocalDate.of(r.anno(), (r.trimestre()-1)*3+1, 1) : null;
        LocalDate end = start == null ? null : start.plusMonths(3).minusDays(1);
        if (start == null || !Objects.equals(start,r.dataInizio()) || !Objects.equals(end,r.dataFine())) a.add(err("PERIODO_NON_VALIDO",null,"Date non coincidenti con il trimestre solare dichiarato."));
        if (!r.periodoAperto()) a.add(err("PERIODO_CHIUSO_O_ASSENTE",null,"Periodo contabile assente o non aperto."));
        if (r.riportoNegativoIniziale()==null || r.riportoNegativoIniziale().signum()<0 || r.riportoNegativoIniziale().scale()>2) a.add(err("RIPORTO_NON_VALIDO",null,"Riporto negativo iniziale mancante, negativo o con più di due decimali."));
        validaConti(r.pianoConti(),a);

        BigDecimal sales=ZERO, buys=ZERO, admitted=ZERO, excluded=ZERO;
        Map<BigDecimal,BigDecimal> salesByRate=new TreeMap<>();
        Set<String> ids=new HashSet<>();
        for (Movimento m : r.movimenti()==null ? List.<Movimento>of() : r.movimenti()) {
            if (m==null) { a.add(err("MOVIMENTO_NULLO",null,"Movimento vuoto.")); continue; }
            String id=m.id()==null?"(senza ID)":m.id();
            if (m.id()==null || m.id().isBlank()) a.add(err("ID_MANCANTE",id,"ID sintetico obbligatorio."));
            else if (!ids.add(m.id())) { a.add(err("DUPLICATO",id,"Movimento duplicato.")); continue; }
            if (m.tipo()==null) { a.add(err("TIPO_MANCANTE",id,"Tipo movimento mancante.")); continue; }
            FonteImporto expectedSource = switch (m.tipo()) {
                case ACQUISTO_AUTO, VENDITA_AUTO -> FonteImporto.TOTALE_DOCUMENTO_LORDO;
                case SPESA_VEICOLO -> FonteImporto.TOTALE_SPESA_LORDA;
                case NOTA_CREDITO_ACQUISTO, NOTA_DEBITO_ACQUISTO, NOTA_CREDITO_VENDITA, NOTA_DEBITO_VENDITA -> FonteImporto.IMPORTO_NOTA_LORDO;
            };
            if (m.fonteImporto()!=expectedSource) a.add(err("FONTE_IMPORTO_INCOERENTE",id,"Fonte importo mancante o incompatibile; attesa "+expectedSource+"."));
            if (m.data()==null || r.dataInizio()==null || r.dataFine()==null || m.data().isBefore(r.dataInizio()) || m.data().isAfter(r.dataFine())) a.add(err("DATA_FUORI_PERIODO",id,"Movimento fuori dal trimestre."));
            if (m.importoLordo()==null || m.importoLordo().signum()<=0 || m.importoLordo().scale()>2) { a.add(err("IMPORTO_NON_VALIDO",id,"Importo lordo deve essere positivo e avere al massimo due decimali.")); continue; }
            BigDecimal amount=money(m.importoLordo());
            boolean purchase=EnumSet.of(TipoMovimento.ACQUISTO_AUTO,TipoMovimento.NOTA_CREDITO_ACQUISTO,TipoMovimento.NOTA_DEBITO_ACQUISTO).contains(m.tipo());
            boolean sale=EnumSet.of(TipoMovimento.VENDITA_AUTO,TipoMovimento.NOTA_CREDITO_VENDITA,TipoMovimento.NOTA_DEBITO_VENDITA).contains(m.tipo());
            if ((purchase||sale||m.tipo()==TipoMovimento.SPESA_VEICOLO) && (m.controparteId()==null||m.controparteId().isBlank())) a.add(err("CONTROPARTE_MANCANTE",id,"Controparte mancante."));
            if (m.veicoloId()==null||m.veicoloId().isBlank()) a.add(err("VEICOLO_MANCANTE",id,"Collegamento veicolo mancante."));
            boolean nota = m.tipo()==TipoMovimento.NOTA_CREDITO_ACQUISTO || m.tipo()==TipoMovimento.NOTA_DEBITO_ACQUISTO
                || m.tipo()==TipoMovimento.NOTA_CREDITO_VENDITA || m.tipo()==TipoMovimento.NOTA_DEBITO_VENDITA;
            if (nota && (m.documentoOrigineId()==null || m.documentoOrigineId().isBlank()))
                a.add(err("DOCUMENTO_ORIGINE_MANCANTE",id,"La nota deve essere collegata al documento originario."));
            if (sale) {
                if (m.aliquotaIva()==null || m.aliquotaIva().signum()<=0 || m.aliquotaIva().compareTo(new BigDecimal("100"))>=0 || m.aliquotaIva().scale()>2)
                    a.add(err("ALIQUOTA_VENDITA_NON_VALIDA",id,"Ogni vendita/rettifica vendita richiede aliquota IVA valida per ripartire il margine."));
                else {
                    BigDecimal signed = m.tipo()==TipoMovimento.NOTA_CREDITO_VENDITA ? amount.negate() : amount;
                    salesByRate.merge(m.aliquotaIva(),signed,BigDecimal::add);
                }
            }
            switch(m.tipo()) {
                case ACQUISTO_AUTO, NOTA_DEBITO_ACQUISTO -> buys=buys.add(amount);
                case NOTA_CREDITO_ACQUISTO -> buys=buys.subtract(amount);
                case VENDITA_AUTO, NOTA_DEBITO_VENDITA -> sales=sales.add(amount);
                case NOTA_CREDITO_VENDITA -> sales=sales.subtract(amount);
                case SPESA_VEICOLO -> {
                    boolean ok=m.spesaAmmessaAlMargine() && (m.tipoSpesa()==TipoSpesa.RIPARAZIONE||m.tipoSpesa()==TipoSpesa.ACCESSORIA) && m.veicoloId()!=null && !m.veicoloId().isBlank();
                    if(ok) admitted=admitted.add(amount);
                    else { excluded=excluded.add(amount); a.add(warn("SPESA_ESCLUSA",id,"Esclusa dal margine; contabilizzazione e IVA ordinaria da classificare separatamente.")); }
                }
            }
            if(m.tipo()==TipoMovimento.SPESA_VEICOLO) journalExpense(r.pianoConti(),m,amount,rows,a);
            else journalDocument(r.pianoConti(),m,amount,rows,a);
        }
        if (buys.signum()<0 || sales.signum()<0) a.add(err("RETTIFICHE_ECCESSIVE",null,"Le note di credito superano il totale degli acquisti o delle vendite del trimestre."));
        BigDecimal margin=money(sales.subtract(buys).subtract(admitted));
        BigDecimal carry=r.riportoNegativoIniziale()==null?ZERO:money(r.riportoNegativoIniziale());
        BigDecimal net=money(margin.subtract(carry));
        BigDecimal carryOut=net.signum()<0?net.abs():ZERO, taxable=ZERO, vat=ZERO;
        List<RipartizioneIva> splits=net.signum()>0?ripartisci(salesByRate,net,a):List.of();
        for(RipartizioneIva split:splits){taxable=taxable.add(split.imponibile());vat=vat.add(split.imposta());}
        taxable=money(taxable);vat=money(vat);
        if(net.signum()>0 && !splits.isEmpty()) {
            if(valid(r.pianoConti()==null?null:r.pianoConti().ricaviMargine()) && valid(r.pianoConti().ivaMargine())) {
                for(RipartizioneIva split:splits) {
                    rows.add(new RigaSimulata(r.pianoConti().ricaviMargine().codice(),"Assestamento IVA margine aliquota "+split.aliquota(),split.imposta(),ZERO,null));
                    rows.add(new RigaSimulata(r.pianoConti().ivaMargine().codice(),"IVA margine aliquota "+split.aliquota(),ZERO,split.imposta(),null));
                }
            } else a.add(err("CONTI_ASSESTAMENTO_MANCANTI",null,"Conti ricavi margine e IVA margine necessari per l'assestamento."));
        }
        BigDecimal debit=ZERO,credit=ZERO;
        for(RigaSimulata x:rows){debit=debit.add(x.dare());credit=credit.add(x.avere());}
        debit=money(debit);credit=money(credit);
        if(debit.compareTo(credit)!=0)a.add(err("QUADRATURA",null,"Dare "+debit+" diverso da Avere "+credit+"."));
        boolean blocked=a.stream().anyMatch(x->"BLOCCO".equals(x.livello()));
        if(blocked)rows.clear();
        return new Risultato(blocked,blocked?"BLOCCATA":"ANTEPRIMA_NON_PERSISTENTE",r.anno(),r.trimestre(),money(sales),money(buys),money(admitted),money(excluded),margin,carry,net,carryOut,taxable,vat,debit,credit,List.copyOf(rows),List.copyOf(a),causali(),List.copyOf(splits),"Stateless: nessuna scrittura o causale salvata. Ipotesi tecnica da validare con il commercialista; spese lorde e IVA sulle spese non sono determinate dal simulatore.");
    }
    private List<RipartizioneIva> ripartisci(Map<BigDecimal,BigDecimal> byRate,BigDecimal margin,List<Anomalia> a) {
        BigDecimal total=byRate.values().stream().reduce(ZERO,BigDecimal::add);
        if(total.signum()<=0 || byRate.isEmpty()) { a.add(err("CORRISPETTIVI_MANCANTI",null,"Margine positivo senza corrispettivi di vendita con aliquota.")); return List.of(); }
        if(byRate.values().stream().anyMatch(v->v.signum()<=0)) { a.add(err("CORRISPETTIVI_NON_POSITIVI",null,"Una aliquota ha corrispettivi netti non positivi dopo le rettifiche.")); return List.of(); }
        BigDecimal allocated=ZERO; List<RipartizioneIva> result=new ArrayList<>();
        List<Map.Entry<BigDecimal,BigDecimal>> entries=new ArrayList<>(byRate.entrySet());
        for(int i=0;i<entries.size();i++) {
            var e=entries.get(i); boolean last=i==entries.size()-1;
            BigDecimal gross=last?money(margin.subtract(allocated)):money(margin.multiply(e.getValue()).divide(total,2,RoundingMode.HALF_UP));
            if(!last) allocated=allocated.add(gross);
            BigDecimal base=money(gross.multiply(new BigDecimal("100")).divide(new BigDecimal("100").add(e.getKey()),2,RoundingMode.HALF_UP));
            BigDecimal tax=money(gross.subtract(base));
            result.add(new RipartizioneIva(e.getKey(),money(e.getValue()),gross,base,tax));
        }
        return result;
    }
    private void validaConti(PianoConti p,List<Anomalia>a){
        if(p==null){a.add(err("PIANO_CONTI_ASSENTE",null,"Piano conti assente."));return;}
        check(p.stockMargine(),Partitario.NESSUNO,"stock margine",a);check(p.fornitori(),Partitario.FORNITORE,"fornitori",a);check(p.clienti(),Partitario.CLIENTE,"clienti",a);check(p.ricaviMargine(),Partitario.NESSUNO,"ricavi margine",a);check(p.ivaMargine(),Partitario.NESSUNO,"IVA margine",a);
        Set<String> codici=new HashSet<>();
        for(Conto conto:Arrays.asList(p.stockMargine(),p.fornitori(),p.clienti(),p.ricaviMargine(),p.ivaMargine())) {
            if(conto!=null && conto.codice()!=null && !conto.codice().isBlank() && !codici.add(conto.codice()))
                a.add(err("CONTO_DUPLICATO",null,"Lo stesso codice conto è assegnato a più ruoli: "+conto.codice()));
        }
    }
    private void check(Conto c,Partitario expected,String label,List<Anomalia>a){
        if(c==null){a.add(err("CONTO_MANCANTE",null,"Conto mancante: "+label));return;}
        if(c.codice()==null||c.codice().isBlank()||!c.attivo()||!c.movimentabile())a.add(err("CONTO_NON_UTILIZZABILE",null,"Conto non codificato, attivo e movimentabile: "+label));
        if(c.partitario()!=expected)a.add(err("PARTITARIO_INCOERENTE",null,"Partitario errato per "+label+"; atteso "+expected+"."));
    }
    private boolean valid(Conto c){return c!=null&&c.codice()!=null&&!c.codice().isBlank()&&c.attivo()&&c.movimentabile();}
    private void journalDocument(PianoConti p,Movimento m,BigDecimal n,List<RigaSimulata>out,List<Anomalia>a){
        if(p==null)return;
        boolean buy=EnumSet.of(TipoMovimento.ACQUISTO_AUTO,TipoMovimento.NOTA_CREDITO_ACQUISTO,TipoMovimento.NOTA_DEBITO_ACQUISTO).contains(m.tipo());
        boolean reverse=m.tipo()==TipoMovimento.NOTA_CREDITO_ACQUISTO||m.tipo()==TipoMovimento.NOTA_CREDITO_VENDITA;
        Conto op=buy?p.stockMargine():p.ricaviMargine(), party=buy?p.fornitori():p.clienti();
        if(!valid(op)||!valid(party))return;
        if(party.partitario()!=(buy?Partitario.FORNITORE:Partitario.CLIENTE)){a.add(err("PARTITARIO_MOVIMENTO",m.id(),"Partitario incompatibile con il movimento."));return;}
        out.add(new RigaSimulata(op.codice(),buy?"Acquisto veicolo margine":"Vendita lorda margine",reverse?ZERO:n,reverse?n:ZERO,null));
        out.add(new RigaSimulata(party.codice(),buy?"Debito fornitore":"Credito cliente",reverse?n:ZERO,reverse?ZERO:n,m.controparteId()));
    }
    private void journalExpense(PianoConti p,Movimento m,BigDecimal n,List<RigaSimulata>out,List<Anomalia>a){
        if(p==null||!valid(p.fornitori()))return;
        Conto cost=m.tipoSpesa()==TipoSpesa.RIPARAZIONE?p.costiRiparazione():m.tipoSpesa()==TipoSpesa.ACCESSORIA?p.costiAccessori():p.altriCosti();
        if(!valid(cost)){a.add(err("CONTO_SPESA_MANCANTE",m.id(),"Conto costo assente o non movimentabile."));return;}
        if(cost.partitario()!=Partitario.NESSUNO){a.add(err("PARTITARIO_SPESA_INCOERENTE",m.id(),"Il conto costo non deve avere un partitario."));return;}
        out.add(new RigaSimulata(cost.codice(),"Costo lordo spesa veicolo; IVA da verificare",n,ZERO,null));
        out.add(new RigaSimulata(p.fornitori().codice(),"Debito fornitore spesa",ZERO,n,m.controparteId()));
    }
    private List<CausaleBozza> causali(){return List.of(
        new CausaleBozza("ACQ_AUTO_MARG_GLOB","Acquisto auto regime margine globale","FATTURA_ACQUISTO",List.of("Dare stock margine","Avere fornitore"),false,"Nessuna IVA a credito."),
        new CausaleBozza("VEN_AUTO_MARG_GLOB","Vendita lorda auto regime margine globale","FATTURA_VENDITA",List.of("Dare cliente","Avere ricavi margine al lordo"),false,"Nessuno scorporo IVA per singola vendita."),
        new CausaleBozza("SPESE_RIP_MARG","Riparazioni collegate al veicolo","FATTURA_ACQUISTO",List.of("Dare costi riparazione","Avere fornitore"),false,"Inclusione nel margine solo se ammesse/documentate."),
        new CausaleBozza("SPESE_ACC_MARG","Spese accessorie collegate al veicolo","FATTURA_ACQUISTO",List.of("Dare costi accessori","Avere fornitore"),false,"Inclusione nel margine solo se ammesse/documentate."),
        new CausaleBozza("NC_ACQ_MARG_GLOB","Nota credito acquisto margine","NOTA_CREDITO_ACQUISTO",List.of("Dare fornitore","Avere stock"),false,"Riduce acquisti del trimestre."),
        new CausaleBozza("ND_ACQ_MARG_GLOB","Nota debito acquisto margine","NOTA_DEBITO_ACQUISTO",List.of("Dare stock","Avere fornitore"),false,"Incrementa acquisti."),
        new CausaleBozza("NC_VEN_MARG_GLOB","Nota credito vendita margine","NOTA_CREDITO_VENDITA",List.of("Dare ricavi","Avere cliente"),false,"Riduce vendite del trimestre."),
        new CausaleBozza("ND_VEN_MARG_GLOB","Nota debito vendita margine","NOTA_DEBITO_VENDITA",List.of("Dare cliente","Avere ricavi"),false,"Incrementa vendite.")
    );}
    private Anomalia err(String c,String ref,String m){return new Anomalia(c,"BLOCCO",ref,m);}
    private Anomalia warn(String c,String ref,String m){return new Anomalia(c,"AVVISO",ref,m);}
    private BigDecimal money(BigDecimal v){return v==null?ZERO:v.setScale(2,RoundingMode.HALF_UP);}
    private Risultato empty(List<Anomalia>a){return new Risultato(true,"BLOCCATA",0,0,ZERO,ZERO,ZERO,ZERO,ZERO,ZERO,ZERO,ZERO,ZERO,ZERO,ZERO,ZERO,List.of(),List.copyOf(a),causali(),List.of(),"Richiesta non valida.");}
}
