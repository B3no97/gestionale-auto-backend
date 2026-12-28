package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.VectoBuildInfo;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.model.Movimento;
import com.example.gestionale_auto.iva.model.EsempioApprendimentoIva;
import com.example.gestionale_auto.iva.repository.EsempioApprendimentoIvaRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import com.example.gestionale_auto.repository.AutoRepository;
import com.example.gestionale_auto.repository.MovimentoRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Percorso di lavoro isolato per campioni T3. Tutte le operazioni sono di lettura:
 * non aggiorna documenti, veicoli, movimenti, registri o liquidazioni.
 */
@Service
@RequiredArgsConstructor
public class CampioneT3Service {
    private final DocumentoAmministrativoRepository documenti;
    private final AutoRepository auto;
    private final MovimentoRepository movimenti;
    private final ObjectMapper mapper;
    private final EsempioApprendimentoIvaRepository esempi;
    private record IntestatarioEvidence(String ruolo,String stato,List<String> fonti,boolean conflitto) {}
    private record VehicleEvidence(List<String> targhe,List<String> vin,List<Auto> candidati,Set<String> fonti) {
        boolean identificativoPresente(){return !targhe.isEmpty()||!vin.isEmpty();}
        boolean univoco(){return candidati.size()==1;}
    }
    private static final Pattern TARGA_TESTO=Pattern.compile("(?i)(?<![A-Z0-9])[A-Z]{2}[\\s-]*[0-9]{3}[\\s-]*[A-Z]{2}(?![A-Z0-9])");
    private static final Pattern VIN_TESTO=Pattern.compile("(?i)(?<![A-Z0-9])[A-HJ-NPR-Z0-9]{17}(?![A-Z0-9])");

    @Transactional(readOnly = true)
    public Map<String,Object> seleziona(LocalDate dal, LocalDate al) {
        validaPeriodo(dal, al);
        List<Map<String,Object>> rows = documenti
            .findAllByDataDocumentoBetweenAndStatoNotOrderByDataDocumentoAscIdAsc(dal, al, DocumentoAmministrativo.Stato.ARCHIVIATO)
            .stream().filter(this::ammesso).map(d -> {
                Map<String,Object> m = new LinkedHashMap<>();
                m.put("documentoId", d.getId()); m.put("tipo", d.getTipo());
                m.put("numeroDocumento", d.getNumeroDocumento()); m.put("dataDocumento", d.getDataDocumento());
                m.put("totale", d.getTotale()); m.put("descrizione", d.getDescrizione());
                JsonNode root = snapshot(d);
                List<String> motivi = criteriRappresentativita(d, root);
                m.put("snapshotDisponibile", d.getDatiEstratti()!=null && !d.getDatiEstratti().isBlank());
                m.put("selezionabile", true);
                m.put("rappresentativo", !motivi.isEmpty());
                m.put("motiviRappresentativita", motivi);
                m.put("naturaN5", contieneN5(root));
                m.put("righeXml", contaRigheSnapshot(root));
                m.put("riepiloghiIva", raccogliRiepiloghi(root).size());
                return m;
            }).toList();
        return Map.ofEntries(Map.entry("versioneEndpoint",VectoBuildInfo.VERSION),
            Map.entry("versioneContratto",VectoBuildInfo.VERSION),Map.entry("versioneGate",VectoBuildInfo.VERSION),Map.entry("dal",dal),Map.entry("al",al),
            Map.entry("documenti",rows),Map.entry("totale",rows.size()),Map.entry("solaLettura",true),
            Map.entry("percorso","CAMPIONE_T3"),Map.entry("nessunaValidazioneReale",true));
    }

    @Transactional(readOnly = true)
    public Map<String,Object> dettaglio(Long id) {
        DocumentoAmministrativo d = documento(id);
        JsonNode root = snapshot(d);
        List<JsonNode> righe = new ArrayList<>();
        raccogliDettaglioLinee(root, righe);
        VehicleEvidence veicoloEvidence=veicoloEvidence(d,root);
        String targa=veicoloEvidence.targhe().isEmpty()?null:veicoloEvidence.targhe().get(0);
        String vin=veicoloEvidence.vin().isEmpty()?null:veicoloEvidence.vin().get(0);
        List<Auto> candidati=veicoloEvidence.candidati();
        Map<String,Object> risultato = new LinkedHashMap<>();
        risultato.put("documentoId",d.getId()); risultato.put("tipo",d.getTipo());
        risultato.put("numeroDocumento",d.getNumeroDocumento()); risultato.put("dataDocumento",d.getDataDocumento());
        risultato.put("intestatario",d.getAnagrafica()==null?null:d.getAnagrafica().getDenominazione());
        risultato.put("descrizioneDocumento",d.getDescrizione());
        risultato.put("righeXml",righe); risultato.put("riepiloghiIva",raccogliRiepiloghi(root));
        risultato.put("suggerimentoVeicolo",Map.of("targaRilevata",Objects.toString(targa,""),
            "vinRilevato",Objects.toString(vin,""),"candidati",candidati.stream().map(this::autoView).toList(),
            "richiedeConfermaManuale",true));
        String contesto=contestoEconomico(d,root);
        risultato.put("ruoloPraticaSuggerito",ruolo(d,root));
        risultato.put("contestoEconomico",contesto);
        risultato.put("classificazioneProposta",classificazionePubblica(contesto));
        risultato.put("statoProposta",statoProposta(contesto));
        risultato.put("diagnosticaAnteprima",diagnosticaDocumento(d,root));
        risultato.put("attestazioneN5",Map.of("naturaN5Presente",contieneN5(root),
            "provenienzaVerificata",false,"mancataDetrazioneDocumentata",false,
            "richiedeConfermaManuale",true));
        risultato.put("snapshotOriginale",root);
        risultato.put("solaLettura",true);
        return risultato;
    }

    @Transactional(readOnly = true)
    public Map<String,Object> anteprima(Long documentoId, Long veicoloId, String ruoloPratica,
                                         boolean provenienzaVerificata, boolean mancataDetrazioneDocumentata) {
        DocumentoAmministrativo d = documento(documentoId);
        JsonNode root = snapshot(d);
        Auto selected = veicoloId==null?null:auto.findById(veicoloId).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND,"Veicolo campione non trovato"));
        if (selected!=null && !veicoloEvidence(d,root).candidati().stream().anyMatch(a->a.getId().equals(selected.getId()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Veicolo non coerente con targa/VIN estratti; serve revisione manuale.");
        }
        BigDecimal costoFattura = valore(root,"totaleDocumento","totale","importoTotale");
        if (costoFattura==null) costoFattura=d.getTotale()==null?BigDecimal.ZERO:d.getTotale();
        List<Movimento> costiVeicolo=selected==null?List.of():movimenti.findByVeicoloIdAndTipo(selected.getId(), Movimento.TipoMovimento.Costo);
        BigDecimal costoMovimenti = costiVeicolo.isEmpty()?null:costiVeicolo.stream().map(Movimento::getImporto)
            .filter(Objects::nonNull).reduce(BigDecimal.ZERO,BigDecimal::add);
        BigDecimal scarto = costoMovimenti==null?null:costoFattura.subtract(costoMovimenti).setScale(2,RoundingMode.HALF_UP);
        String statoRiconciliazione=scarto==null?"NON_CALCOLABILE"
            :scarto.abs().compareTo(new BigDecimal("0.02"))<=0?"COERENTE":"DA_RICONCILIARE";
        String esitoRiconciliazione=scarto==null?"NON_CALCOLABILE"
            :scarto.abs().compareTo(new BigDecimal("0.02"))<=0?"COERENTE":"SCARTO";
        boolean n5=contieneN5(root);
        return Map.ofEntries(
            Map.entry("documentoId",documentoId),Map.entry("veicoloConfermato",selected==null?Map.of():autoView(selected)),
            Map.entry("ruoloPratica",Objects.toString(ruoloPratica,"DA_CONFERMARE")),
            Map.entry("attestazioneN5",Map.of("presente",n5,"provenienzaVerificata",provenienzaVerificata,
                "mancataDetrazioneDocumentata",mancataDetrazioneDocumentata,
                "completa",!n5||(provenienzaVerificata&&mancataDetrazioneDocumentata))),
            Map.entry("riconciliazione",Map.of("costoFattura",costoFattura,"costoMovimenti",Objects.toString(costoMovimenti,"NON_DISPONIBILE"),
                "scarto",Objects.toString(scarto,"NON_CALCOLABILE"),"stato",statoRiconciliazione,"esito",esitoRiconciliazione)),
            Map.entry("effettoCampione",Map.of("margine","SIMULAZIONE_NON_CONTABILE",
                "creditoOrdinario","NON_CALCOLATO_SENZA_CLASSIFICAZIONE_CONFERMATA",
                "creditoSospeso","IMPORTO_NON_VALIDATO")),
            Map.entry("confermabileComeApprendimento",true),Map.entry("applicato",false),
            Map.entry("nessunaValidazioneFiscale",true),Map.entry("nessunaLiquidazione",true));
    }


    @Transactional(readOnly = true)
    public Map<String,Object> anteprimaAggregata(List<Long> ids, LocalDate dal, LocalDate al) {
        validaPeriodo(dal, al);
        if(ids==null||ids.size()!=8||new HashSet<>(ids).size()!=ids.size()||ids.stream().anyMatch(Objects::isNull))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Il campione deve contenere esattamente 8 ID distinti.");
        Set<Long> candidati=documenti.findAllByDataDocumentoBetweenAndStatoNotOrderByDataDocumentoAscIdAsc(
            dal,al,DocumentoAmministrativo.Stato.ARCHIVIATO).stream().filter(this::ammesso)
            .map(DocumentoAmministrativo::getId).collect(java.util.stream.Collectors.toSet());
        if(!candidati.containsAll(ids))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Ogni ID selezionato deve appartenere ai candidati del periodo; ricaricare la selezione.");

        BigDecimal acquisti=BigDecimal.ZERO, vendite=BigDecimal.ZERO;
        BigDecimal ivaOrdinaria=BigDecimal.ZERO, ivaSospesa=BigDecimal.ZERO, ivaDaVerificare=BigDecimal.ZERO;
        BigDecimal impostaDichiarataDocumenti=BigDecimal.ZERO, impostaDichiarataIvaRiconciliata=BigDecimal.ZERO;
        BigDecimal margineLordoRiparazioni=BigDecimal.ZERO, margineLordoPraticheAcquisto=BigDecimal.ZERO;
        List<Map<String,Object>> dettaglioMargini=new ArrayList<>();
        int n5=0, daVerificare=0, riepiloghiLetti=0;
        Map<String,Map<String,Object>> componentiFiscali=new LinkedHashMap<>();
        boolean quadraturaDocumenti=true;
        List<Map<String,Object>> dettaglio=new ArrayList<>();
        List<Map<String,Object>> dettaglioDocumenti=new ArrayList<>();
        for(Long id:ids){
            DocumentoAmministrativo d=documento(id);
            if(d.getDataDocumento()==null||d.getDataDocumento().isBefore(dal)||d.getDataDocumento().isAfter(al))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"Documento fuori dal periodo selezionato.");
            JsonNode root=snapshot(d);
            BigDecimal totale=d.getTotale()==null?BigDecimal.ZERO:d.getTotale();
            String contesto=contestoEconomico(d,root);
            Map<String,Object> diagnostica=diagnosticaDocumento(d,root);
            List<JsonNode> riepiloghi=raccogliRiepiloghi(root);
            BigDecimal dichiarata=d.getImposta();
            BigDecimal impostaRiepiloghiAttesa=riepiloghi.stream()
                .map(r->decimalDiretto(r,"imposta","Imposta")).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO,BigDecimal::add);
            boolean margineDocumentale=Set.of("PRATICA_ACQUISTO_PROPOSTA","RIPARAZIONE_MARGINE_PROPOSTA").contains(contesto);
            boolean quadraturaDichiarataIncoerente=dichiarata!=null&&!margineDocumentale
                &&dichiarata.subtract(impostaRiepiloghiAttesa).abs().compareTo(new BigDecimal("0.01"))>0;
            boolean riepilogoIncerto=riepiloghiInConflitto(root)||quadraturaDichiarataIncoerente;
            boolean documentoN5=false;
            BigDecimal impostaRiepiloghi=BigDecimal.ZERO;
            if(riepiloghi.isEmpty()) {
                BigDecimal imposta=d.getImposta()==null?BigDecimal.ZERO:d.getImposta();
                if(imposta.compareTo(BigDecimal.ZERO)>0
                        &&!Set.of("PRATICA_ACQUISTO_PROPOSTA","RIPARAZIONE_MARGINE_PROPOSTA").contains(contesto)) {
                    ivaDaVerificare=ivaDaVerificare.add(imposta);
                    riepilogoIncerto=true;
                    dettaglio.add(rigaDettaglio(id,d,0,"NON_DISPONIBILE",BigDecimal.ZERO,BigDecimal.ZERO,
                        imposta,"DA_VERIFICARE",contesto));
                }
            } else {
                riepiloghiLetti+=riepiloghi.size();
                int numeroRiga=0;
                for(JsonNode r:riepiloghi) {
                    numeroRiga++;
                    BigDecimal imposta=decimalDiretto(r,"imposta","Imposta");
                    BigDecimal aliquota=decimalDiretto(r,"aliquotaIva","AliquotaIVA","aliquota","Aliquota");
                    BigDecimal imponibile=decimalDiretto(r,"imponibile","ImponibileImporto");
                    String natura=valoreDiretto(r,"natura","Natura");
                    if(imposta==null) {
                        riepilogoIncerto=true;
                        dettaglio.add(rigaDettaglio(id,d,numeroRiga,Objects.toString(natura,"NON_ESPOSTA"),
                            aliquota,imponibile,null,"DA_VERIFICARE",contesto));
                        continue;
                    }
                    impostaRiepiloghi=impostaRiepiloghi.add(imposta);
                    String proposta=riepilogoIncerto?"DA_VERIFICARE":propostaRiepilogo(d,root,natura,aliquota,contesto);
                    accumulaComponenteFiscale(componentiFiscali,natura,aliquota,valoreDiretto(r,"esigibilitaIva","EsigibilitaIVA"),imponibile,imposta,proposta,contesto);
                    switch(proposta) {
                        case "SOSPESO" -> { ivaSospesa=ivaSospesa.add(imposta); if(normalizzaNatura(natura).startsWith("N5"))documentoN5=true; }
                        case "ORDINARIO" -> ivaOrdinaria=ivaOrdinaria.add(imposta);
                        case "MARGINE_LORDO_PROPOSTO" -> { /* proposta economica condizionata, non credito IVA */ }
                        default -> { ivaDaVerificare=ivaDaVerificare.add(imposta); riepilogoIncerto=true; }
                    }
                    dettaglio.add(rigaDettaglio(id,d,numeroRiga,Objects.toString(natura,"NON_ESPOSTA"),
                        aliquota,imponibile,imposta,proposta,contesto));
                }
            }
            if(dichiarata!=null) {
                impostaDichiarataDocumenti=impostaDichiarataDocumenti.add(dichiarata);
                if(!Set.of("PRATICA_ACQUISTO_PROPOSTA","RIPARAZIONE_MARGINE_PROPOSTA").contains(contesto))
                    impostaDichiarataIvaRiconciliata=impostaDichiarataIvaRiconciliata.add(dichiarata);
                if(quadraturaDichiarataIncoerente)quadraturaDocumenti=false;
            }
            if(documentoN5)n5++;
            boolean tipoNonDirezionale=d.getTipo()!=DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO
                &&d.getTipo()!=DocumentoAmministrativo.Tipo.ATTO_ACQUISTO
                &&d.getTipo()!=DocumentoAmministrativo.Tipo.FATTURA_VENDITA
                &&d.getTipo()!=DocumentoAmministrativo.Tipo.ATTO_VENDITA;
            if(richiedeVerifica(d,root)||riepilogoIncerto||tipoNonDirezionale
                    ||"ALTRO".equals(contesto)||"DA_VERIFICARE".equals(contesto))daVerificare++;
            if(d.getTipo()==DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO||d.getTipo()==DocumentoAmministrativo.Tipo.ATTO_ACQUISTO)acquisti=acquisti.add(totale);
            else if(d.getTipo()==DocumentoAmministrativo.Tipo.FATTURA_VENDITA||d.getTipo()==DocumentoAmministrativo.Tipo.ATTO_VENDITA)vendite=vendite.add(totale);
            if("RIPARAZIONE_MARGINE_PROPOSTA".equals(contesto)) {
                BigDecimal margine=dichiarata!=null&&dichiarata.signum()!=0?dichiarata:dettaglio.stream()
                    .filter(row -> Objects.equals(row.get("documentoId"),id))
                    .map(row -> parseDecimal(Objects.toString(row.get("imposta"),"")))
                    .filter(Objects::nonNull).reduce(BigDecimal.ZERO,BigDecimal::add);
                margineLordoRiparazioni=margineLordoRiparazioni.add(margine);
                if(margine.compareTo(BigDecimal.ZERO)>0) dettaglioMargini.add(Map.of("documentoId",id,
                    "numeroDocumento",Objects.toString(d.getNumeroDocumento(),""),"componente","RIPARAZIONE",
                    "importo",margine,"concorreTotaleIva",false,"stato","MARGINE_LORDO_PROPOSTO",
                    "regimeVeicolo","NON_CLASSIFICATO_DA_CONFERMARE","condizione","Confermare identità veicolo e regime IVA prima di qualsiasi trattamento fiscale",
                    "fonte","IMPOSTA_DOCUMENTO_O_RIEPILOGO_CANONICO"));
            }
            if("PRATICA_ACQUISTO_PROPOSTA".equals(contesto)) {
                BigDecimal margine=dichiarata!=null&&dichiarata.signum()!=0?dichiarata:dettaglio.stream()
                    .filter(row -> Objects.equals(row.get("documentoId"),id))
                    .map(row -> parseDecimal(Objects.toString(row.get("imposta"),"")))
                    .filter(Objects::nonNull).reduce(BigDecimal.ZERO,BigDecimal::add);
                margineLordoPraticheAcquisto=margineLordoPraticheAcquisto.add(margine);
                if(margine.compareTo(BigDecimal.ZERO)>0) dettaglioMargini.add(Map.of("documentoId",id,
                    "numeroDocumento",Objects.toString(d.getNumeroDocumento(),""),"componente","PRATICA_ACQUISTO",
                    "importo",margine,"concorreTotaleIva",false,"stato","MARGINE_LORDO_PROPOSTO",
                    "regimeVeicolo","NON_CLASSIFICATO_DA_CONFERMARE","condizione","Confermare intestatario M&C, veicolo univoco e regime IVA prima di qualsiasi trattamento fiscale",
                    "fonte","IMPOSTA_DOCUMENTO_O_RIEPILOGO_CANONICO"));
            }
            dettaglioDocumenti.add(Map.ofEntries(
                Map.entry("documentoId",id),Map.entry("numeroDocumento",Objects.toString(d.getNumeroDocumento(),"")),
                Map.entry("contestoEconomico",contesto),Map.entry("classificazioneProposta",classificazionePubblica(contesto)),
                Map.entry("statoProposta",statoProposta(contesto)),Map.entry("diagnostica",diagnostica),
                Map.entry("impostaDichiarata",Objects.toString(dichiarata,"NON_DISPONIBILE")),
                Map.entry("concorreTotaleIva",!Set.of("PRATICA_ACQUISTO_PROPOSTA","RIPARAZIONE_MARGINE_PROPOSTA").contains(contesto)),
                Map.entry("margineLordoComponente", Set.of("PRATICA_ACQUISTO","RIPARAZIONE_MARGINE").contains(contesto)
                    ?Objects.toString(dichiarata!=null&&dichiarata.signum()!=0?dichiarata:dettaglio.stream()
                        .filter(row -> Objects.equals(row.get("documentoId"),id))
                        .map(row -> parseDecimal(Objects.toString(row.get("imposta"),"")))
                        .filter(Objects::nonNull).reduce(BigDecimal.ZERO,BigDecimal::add),"0.00"):""),
                Map.entry("impostaRiepiloghiDeduplicata",impostaRiepiloghi),
                Map.entry("quadraturaDocumento",dichiarata==null?"NON_CALCOLABILE":
                    (dichiarata.subtract(impostaRiepiloghi).abs().compareTo(new BigDecimal("0.01"))<=0))));
        }
        BigDecimal ordinaria=ivaOrdinaria.setScale(2,RoundingMode.HALF_UP);
        BigDecimal sospesa=ivaSospesa.setScale(2,RoundingMode.HALF_UP);
        BigDecimal verificare=ivaDaVerificare.setScale(2,RoundingMode.HALF_UP);
        BigDecimal totaleIva=ordinaria.add(sospesa).add(verificare).setScale(2,RoundingMode.HALF_UP);
        BigDecimal differenza=impostaDichiarataIvaRiconciliata.subtract(totaleIva).setScale(2,RoundingMode.HALF_UP);
        BigDecimal margineLordoComponenti=margineLordoRiparazioni.add(margineLordoPraticheAcquisto)
            .setScale(2,RoundingMode.HALF_UP);
        boolean quadraturaCampione=quadraturaDocumenti&&differenza.abs().compareTo(new BigDecimal("0.01"))<=0;
        return Map.ofEntries(Map.entry("versioneEndpoint",VectoBuildInfo.VERSION),
            Map.entry("versioneContratto",VectoBuildInfo.VERSION),Map.entry("versioneGate",VectoBuildInfo.VERSION),Map.entry("dal",dal),Map.entry("al",al),
            Map.entry("candidatiDisponibili",candidati.size()),Map.entry("documentiSelezionati",ids.size()),
            Map.entry("documentoIds",List.copyOf(ids)),Map.entry("documenti",ids.size()),Map.entry("acquisti",acquisti),
            Map.entry("vendite",vendite),Map.entry("margineLordoSimulato",vendite.subtract(acquisti)),
            Map.entry("margineLordoRiparazioniStimato",margineLordoRiparazioni.setScale(2,RoundingMode.HALF_UP)),
            Map.entry("margineLordoPraticheAcquistoStimato",margineLordoPraticheAcquisto.setScale(2,RoundingMode.HALF_UP)),
            Map.entry("margineLordoComponentiStimato",margineLordoComponenti),
            Map.entry("margineLordoProposto",margineLordoComponenti),Map.entry("statoMargine","MARGINE_LORDO_PROPOSTO"),
            Map.entry("condizioneMargine","Conferma manuale del veicolo, intestatario e regime IVA: il regime non è classificato né confermato da questa anteprima."),
            Map.entry("dettaglioMargini",dettaglioMargini),
            Map.entry("creditoOrdinarioStimato",ordinaria),Map.entry("creditoSospesoStimato",sospesa),
            Map.entry("ivaDaVerificareStimata",verificare),Map.entry("totaleIvaRiconciliato",totaleIva),
            Map.entry("impostaDichiarataDocumenti",impostaDichiarataDocumenti.setScale(2,RoundingMode.HALF_UP)),
            Map.entry("impostaDichiarataIvaRiconciliata",impostaDichiarataIvaRiconciliata.setScale(2,RoundingMode.HALF_UP)),
            Map.entry("differenzaQuadraturaCampione",differenza),Map.entry("quadraturaCampione",quadraturaCampione),
            Map.entry("dettaglioIva",new ArrayList<>(componentiFiscali.values())),Map.entry("dettaglioDocumenti",dettaglioDocumenti),
            Map.entry("riepiloghiDocumento",riepiloghiLetti),Map.entry("riepiloghiIvaCanonici",componentiFiscali.size()),
            Map.entry("componentiFiscali",new ArrayList<>(componentiFiscali.values())),
            Map.entry("dettaglioRiepiloghiDocumento",dettaglio),
            Map.entry("righeDettaglioRiepiloghi",dettaglio.stream().filter(row -> ((Number)row.get("riga")).intValue()>0).count()),
            Map.entry("conteggiDettaglioCoerenti",dettaglio.size()==riepiloghiLetti),Map.entry("classificazioneDisgiunta",true),Map.entry("statoStima","STIMA_PROPOSTA_NON_CONFERMATA"),
            Map.entry("documentiN5",n5),Map.entry("documentiDaVerificare",daVerificare),
            Map.entry("riepiloghiIvaAnalizzati",riepiloghiLetti),Map.entry("natura","STIMA_PROPOSTA_NON_CONFERMATA"),
            Map.entry("applicato",false),Map.entry("nessunaRegistrazione",true),
            Map.entry("nessunaValidazioneFiscale",true),Map.entry("nessunaLiquidazione",true));
    }

    private void accumulaComponenteFiscale(Map<String,Map<String,Object>> componenti,String natura,
            BigDecimal aliquota,String esigibilita,BigDecimal imponibile,BigDecimal imposta,String proposta,String contesto) {
        String chiave=normalizzaNatura(natura)+"|"+decimalKey(aliquota)+"|"+normalizzaNatura(esigibilita)+"|"+contesto;
        Map<String,Object> componente=componenti.computeIfAbsent(chiave,k->{
            Map<String,Object> row=new LinkedHashMap<>();
            row.put("chiave",k);row.put("natura",Objects.toString(natura,"NON_ESPOSTA"));
            row.put("aliquota",Objects.toString(aliquota,"NON_DISPONIBILE"));
            row.put("esigibilita",Objects.toString(esigibilita,"NON_ESPOSTA"));
            row.put("imponibile",BigDecimal.ZERO);row.put("imposta",BigDecimal.ZERO);
            row.put("contestoEconomico",contesto);row.put("documenti",0);row.put("proposta",proposta);row.put("etichetta","STIMA_PROPOSTA_NON_CONFERMATA");
            return row;
        });
        componente.put("imponibile",((BigDecimal)componente.get("imponibile")).add(Objects.requireNonNullElse(imponibile,BigDecimal.ZERO)));
        componente.put("imposta",((BigDecimal)componente.get("imposta")).add(Objects.requireNonNullElse(imposta,BigDecimal.ZERO)));
        componente.put("documenti",((Integer)componente.get("documenti"))+1);
        if(!Objects.equals(componente.get("proposta"),proposta))componente.put("proposta","DA_VERIFICARE");
    }

    private Map<String,Object> rigaDettaglio(Long id,DocumentoAmministrativo d,int numeroRiga,String natura,
            BigDecimal aliquota,BigDecimal imponibile,BigDecimal imposta,String proposta,String contesto) {
        Map<String,Object> row=new LinkedHashMap<>();
        row.put("documentoId",id);row.put("numeroDocumento",Objects.toString(d.getNumeroDocumento(),""));
        row.put("riga",numeroRiga);row.put("natura",natura);row.put("aliquota",Objects.toString(aliquota,"NON_DISPONIBILE"));
        row.put("imponibile",Objects.toString(imponibile,"NON_DISPONIBILE"));
        row.put("imposta",Objects.toString(imposta,"NON_DISPONIBILE"));row.put("proposta",proposta);
        row.put("contestoEconomico",contesto);row.put("etichetta","STIMA_PROPOSTA_NON_CONFERMATA");
        return row;
    }

    private String propostaRiepilogo(DocumentoAmministrativo d,JsonNode root,String natura,BigDecimal aliquota,String contesto) {
        String n=normalizzaNatura(natura);
        if(n.startsWith("N5"))return "SOSPESO";
        if(Set.of("PRATICA_VENDITA","CARBURANTE").contains(contesto))return "SOSPESO";
        if(Set.of("PRATICA_ACQUISTO_PROPOSTA","RIPARAZIONE_MARGINE_PROPOSTA").contains(contesto))return "MARGINE_LORDO_PROPOSTO";
        if(!n.isBlank())return "DA_VERIFICARE";
        return "ORDINARIO_EVIDENZIATO".equals(contesto)
            &&aliquota!=null&&aliquota.compareTo(BigDecimal.ZERO)>0?"ORDINARIO":"DA_VERIFICARE";
    }

    private String contestoEconomico(DocumentoAmministrativo d,JsonNode root) {
        String fornitore=fornitoreDocumento(d,root);
        String descrizioni=descrizioniDocumento(d,root);
        List<String> nature=raccogliRiepiloghi(root).stream()
            .map(r->Objects.toString(valoreDiretto(r,"natura","Natura"),"")).toList();
        String direzione=ruolo(d,root);
        if(!nature.isEmpty()&&nature.stream().map(this::normalizzaNatura).allMatch(n->n.startsWith("N5"))
                &&!"DA_CONFERMARE".equals(direzione))return "VEICOLO_N5";
        var economica=ClassificazioneEconomicaPreview.classificaDocumento(fornitore,descrizioni,nature);
        if(economica.conflitto())return "DA_VERIFICARE";
        String categoria=economica.categoria();
        if(Set.of("PRATICHE_TRASFERIMENTO","RICAMBI_RIPARAZIONI").contains(categoria)
                &&!descrizioneCoerenteConCategoria(categoria,descrizioni))return "DA_VERIFICARE";
        if("CARBURANTE".equals(categoria)&&"ACQUISTO".equals(direzione))return "CARBURANTE";
        VehicleEvidence veicolo=veicoloEvidence(d,root);
        boolean identificativo=veicolo.identificativoPresente();
        List<Auto> collegamenti=veicolo.candidati();
        boolean veicoloUnivoco=collegamenti.size()==1;
        boolean ordinario=regimeVeicoloOrdinarioConfermato(root);
        if("PRATICHE_TRASFERIMENTO".equals(categoria)) {
            if("VENDITA".equals(direzione))return "PRATICA_VENDITA";
            if(!"ACQUISTO".equals(direzione)||!intestatarioMCEsplicito(d,root))return "DA_VERIFICARE";
            if(ordinario||!identificativo||!veicoloUnivoco)return "DA_VERIFICARE";
            return "PRATICA_ACQUISTO_PROPOSTA";
        }
        if("RICAMBI_RIPARAZIONI".equals(categoria)) {
            if(!"ACQUISTO".equals(direzione))return "DA_VERIFICARE";
            if(ordinario||!identificativo||!veicoloUnivoco)return "DA_VERIFICARE";
            return "RIPARAZIONE_MARGINE_PROPOSTA";
        }
        if("ACQUISTO".equals(direzione)&&Set.of("STAMPANTE","COMMERCIALISTA","PUBBLICITA_SUBITO",
                "PASTO","SPESE_ACCESSORIE").contains(categoria))return "ORDINARIO_EVIDENZIATO";
        return "ALTRO";
    }

    private String fornitoreDocumento(DocumentoAmministrativo d,JsonNode root) {
        String value=d.getAnagrafica()==null?"":Objects.toString(d.getAnagrafica().getDenominazione(),"");
        return value.isBlank()?Objects.toString(primo(root,"denominazione","Denominazione"),""):value;
    }

    private String descrizioniDocumento(DocumentoAmministrativo d,JsonNode root) {
        StringBuilder descriptions=new StringBuilder(Objects.toString(d.getDescrizione(),""));
        appendDescrizioniSnapshot(root,descriptions,new HashSet<>());
        List<JsonNode> lines=new ArrayList<>();raccogliDettaglioLinee(root,lines);
        for(JsonNode line:lines) {
            String value=valoreDiretto(line,"descrizione","Descrizione");
            if(value!=null&&!value.isBlank())descriptions.append(' ').append(value);
        }
        return descriptions.toString();
    }

    private boolean descrizioneCoerenteConCategoria(String categoria,String descrizioni) {
        String testo=normalizza(descrizioni);
        return switch(categoria) {
            case "PRATICHE_TRASFERIMENTO" -> List.of("PRATICA","TRASFER","PASSAG","VOLTUR","PROPRIET","INTESTAZ","PRA")
                .stream().anyMatch(testo::contains);
            case "RICAMBI_RIPARAZIONI" -> List.of("RIPAR","MANUTENZ","CARROZZ","MANODOPER",
                "RICAMB","TAGLIAND","PNEUMATIC","REVISION").stream().anyMatch(testo::contains);
            default -> true;
        };
    }

    private String classificazionePubblica(String contesto) {
        return Set.of("PRATICA_ACQUISTO_PROPOSTA","RIPARAZIONE_MARGINE_PROPOSTA").contains(contesto)
            ?"MARGINE_LORDO_PROPOSTO":contesto;
    }

    private String statoProposta(String contesto) {
        return "MARGINE_LORDO_PROPOSTO".equals(classificazionePubblica(contesto))
            ?"STIMA_PROPOSTA_NON_CONFERMATA":contesto;
    }

    /** Diagnostica non sensibile: separa i motivi bloccanti dalle condizioni di una stima. */
    private Map<String,Object> diagnosticaDocumento(DocumentoAmministrativo d,JsonNode root) {
        VehicleEvidence veicolo=veicoloEvidence(d,root);
        List<Auto> matches=veicolo.candidati();
        String role=ruolo(d,root);
        List<JsonNode> lines=new ArrayList<>();raccogliDettaglioLinee(root,lines);
        String descriptions=descrizioniDocumento(d,root);
        String snapshotDescription=primo(root,"descrizione","causale","tipoPratica");
        List<String> nature=raccogliRiepiloghi(root).stream().map(x->Objects.toString(valoreDiretto(x,"natura","Natura"),"")).toList();
        var economic=ClassificazioneEconomicaPreview.classificaDocumento(fornitoreDocumento(d,root),descriptions,nature);
        String context=contestoEconomico(d,root);
        boolean ordinary=regimeVeicoloOrdinarioConfermato(root);
        IntestatarioEvidence holder=intestatarioEvidence(d,root);
        boolean target=Set.of("PRATICHE_TRASFERIMENTO","RICAMBI_RIPARAZIONI").contains(economic.categoria());
        boolean identifier=veicolo.identificativoPresente();
        List<String> reasons=new ArrayList<>(),conditions=new ArrayList<>();
        if(target&&!identifier)reasons.add("IDENTIFICATIVO_VEICOLO_ASSENTE");
        if(target&&identifier&&matches.isEmpty())reasons.add("NESSUN_VEICOLO_COINCIDENTE");
        if(target&&matches.size()>1)reasons.add("VEICOLO_NON_UNIVOCO");
        if(target&&ordinary)reasons.add("REGIME_ORDINARIO_CONFERMATO_BLOCCA_MARGINE");
        if("PRATICHE_TRASFERIMENTO".equals(economic.categoria())) {
            if(holder.conflitto())reasons.add("INTESTATARIO_CONFLITTUALE");
            else if(holder.ruolo()==null)reasons.add("INTESTATARIO_NON_DISPONIBILE");
        }
        if("DA_CONFERMARE".equals(role)&&target&&!"PRATICHE_TRASFERIMENTO".equals(economic.categoria()))reasons.add("RUOLO_PRATICA_AMBIGUO");
        if(economic.conflitto())reasons.add("CATEGORIA_ECONOMICA_IN_CONFLITTO");
        if(descriptions.isBlank())reasons.add("DESCRIZIONI_ASSENTI");
        if(target&&!"PRATICA_VENDITA".equals(context)&&!Set.of("PRATICA_ACQUISTO_PROPOSTA","RIPARAZIONE_MARGINE_PROPOSTA").contains(context)
                &&!reasons.contains("REGIME_ORDINARIO_CONFERMATO_BLOCCA_MARGINE")
                &&!reasons.contains("INTESTATARIO_NON_DISPONIBILE")&&!reasons.contains("INTESTATARIO_CONFLITTUALE")
                &&!reasons.contains("IDENTIFICATIVO_VEICOLO_ASSENTE")&&!reasons.contains("NESSUN_VEICOLO_COINCIDENTE")
                &&!reasons.contains("VEICOLO_NON_UNIVOCO"))
            reasons.add("DESCRIZIONE_NON_COHERENTE_CON_PROPOSTA");
        boolean proposed=Set.of("PRATICA_ACQUISTO_PROPOSTA","RIPARAZIONE_MARGINE_PROPOSTA").contains(context);
        if(proposed&&!ordinary)conditions.add("REGIME_NON_CLASSIFICATO_DA_CONFERMARE");
        if(proposed)conditions.add("CONFERMA_MANUALE_VEICOLO_E_DOCUMENTI");
        if(descriptions.isBlank()||!veicolo.identificativoPresente())conditions.add("RIANALISI_NECESSARIA");
        if(!root.path("xmlCompleto").isMissingNode())conditions.add("FALLBACK_XML_COMPLETO_DISPONIBILE");
        Map<String,Object> out=new LinkedHashMap<>();
        out.put("documentoId",d.getId());
        out.put("veicolo",Map.of("targaPresente",!veicolo.targhe().isEmpty(),"vinPresente",!veicolo.vin().isEmpty(),
            "targheEstratte",veicolo.targhe(),"vinEstratti",veicolo.vin(),"candidati",matches.size(),"univoco",matches.size()==1,
            "fonti",List.copyOf(veicolo.fonti())));
        out.put("regimeVeicolo",Map.of("confermato",ordinary,"stato",ordinary?"ORDINARIO_CONFERMATO":"NON_CLASSIFICATO_DA_CONFERMARE"));
        out.put("intestatario",Map.of("esplicitoPresente",holder.ruolo()!=null,"anagraficaCollegata",d.getAnagrafica()!=null,
            "ruolo",Objects.toString(role,"DA_CONFERMARE"),"evidenza",holder.stato(),"fonti",holder.fonti(),
            "patternVeicoloPratica",holder.fonti().contains("PATTERN_VEICOLO_PRATICA"),"conflitto",holder.conflitto()));
        out.put("categoriaEconomica",economic.categoria());
        out.put("classificazioneProposta",classificazionePubblica(context));
        out.put("statoProposta",statoProposta(context));
        boolean xmlFallback=!root.path("xmlCompleto").isMissingNode()||!root.path("campiDocumento").path("xmlCompleto").isMissingNode();
        String fallback=xmlFallback&&(!root.has("righe")||!root.has("veicolo"))?"XML_COMPLETO_READ_ONLY"
            :descriptions.isBlank()?"RIANALISI_NECESSARIA":"SNAPSHOT_STRUTTURATO";
        List<String> fontiDescrizioni=new ArrayList<>();
        if(d.getDescrizione()!=null&&!d.getDescrizione().isBlank())fontiDescrizioni.add("DESCRIZIONE_DOCUMENTO");
        if(descrizioniSnapshotPresenti(root))fontiDescrizioni.add("SNAPSHOT_LEGACY_O_XML");
        if(!lines.isEmpty())fontiDescrizioni.add("RIGHE_DETTAGLIO_LINEE");
        if(xmlFallback)fontiDescrizioni.add("XML_COMPLETO_READ_ONLY");
        out.put("descrizioni",Map.of("documentoPresente",d.getDescrizione()!=null&&!d.getDescrizione().isBlank(),
            "snapshotPresente",snapshotDescription!=null&&!snapshotDescription.isBlank(),"righeXml",lines.size(),
            "campiDescrittiviPresenti",descrizioniSnapshotPresenti(root),"xmlCompletoPresente",xmlFallback,
            "testoPresente",!descriptions.isBlank(),"fallbackUsato",fallback,"fonti",fontiDescrizioni));
        out.put("motivi",reasons);
        out.put("motivoStato",reasons.isEmpty()?"EVIDENZE_MINIME_PRESENTI":String.join("|",reasons));
        out.put("condizioni",conditions);
        out.put("condizioneStato",conditions.isEmpty()?"NESSUNA_CONDIZIONE_AGGIUNTIVA":String.join("|",conditions));
        return out;
    }
    private BigDecimal parseDecimal(String value) {
        if(value==null||value.isBlank()||"NON_DISPONIBILE".equals(value))return null;
        try{return new BigDecimal(value.replace(",",".").trim());}catch(Exception e){return null;}
    }

    private String normalizzaNatura(String value) {
        String n=normalizza(Objects.toString(value,""));
        return Set.of("NONESPOSTA","NONDISPONIBILE","DAVERIFICARE","ND","NULL","NONE").contains(n)?"":n;
    }

    @Transactional
    public Map<String,Object> conferma(Long id, Map<String,Object> input, String reviewer) {
        if(reviewer==null||!"admin".equalsIgnoreCase(reviewer.trim()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Conferma campione T3 riservata all'utente admin.");
        DocumentoAmministrativo d=documento(id); JsonNode root=snapshot(d);
        Long vehicleId=longValue(input.get("veicoloId"));
        String ruolo=Objects.toString(input.get("ruoloPratica"),"");
        if(!Set.of("ACQUISTO","VENDITA").contains(ruolo))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Confermare manualmente il ruolo ACQUISTO o VENDITA.");
        boolean provenienza=Boolean.TRUE.equals(input.get("provenienzaVerificata"));
        boolean nonDetrazione=Boolean.TRUE.equals(input.get("mancataDetrazioneDocumentata"));
        boolean n5=contieneN5(root);
        if(n5&&(!provenienza||!nonDetrazione))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"N5 richiede provenienza verificata e mancata detrazione documentata.");
        Auto selected=vehicleId==null?null:auto.findById(vehicleId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Veicolo non trovato."));
        if(selected!=null&&!candidati(primo(root,"targa","Targa","numeroTarga","vehiclePlate"),primo(root,"vin","VIN","numeroTelaio","NumeroTelaio")).stream().anyMatch(a->a.getId().equals(vehicleId))
                && !Boolean.TRUE.equals(input.get("confermaVeicoloManuale")))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Veicolo diverso dal suggerimento: confermare esplicitamente la correzione manuale.");
        String classificazione=Objects.toString(input.get("classificazione"),"CAMPIONE_T3_DA_VALUTARE");
        String trattamento=Objects.toString(input.get("trattamento"),"NON_APPLICATO");
        String motivazione=Objects.toString(input.get("motivazione"),"Conferma campione T3");
        Map<String,Object> sample=new LinkedHashMap<>();
        sample.put("origine","CAMPIONE_T3"); sample.put("applicato",false); sample.put("documentoId",id);
        sample.put("snapshotOriginale",root); sample.put("veicoloId",vehicleId); sample.put("confermaVeicoloManuale",Boolean.TRUE.equals(input.get("confermaVeicoloManuale"))); sample.put("ruoloPratica",ruolo);
        sample.put("provenienzaVerificata",provenienza); sample.put("mancataDetrazioneDocumentata",nonDetrazione);
        sample.put("naturaN5",n5); sample.put("classificazioneCampione",classificazione);
        sample.put("trattamentoCampione",trattamento); sample.put("motivazione",motivazione);
        String feature;
        try{feature=mapper.writeValueAsString(sample);}catch(Exception e){throw new IllegalStateException("Snapshot campione non serializzabile",e);}
        String snapshotHash=sha256(root.toString()), fingerprint=sha256(id+"|CAMPIONE_T3|"+snapshotHash+"|"+feature);
        Optional<EsempioApprendimentoIva> existing=esempi.findByFingerprint(fingerprint);
        if(existing.isPresent()) return Map.of("esempioId",existing.get().getId(),"origine","CAMPIONE_T3","applicato",false,"idempotente",true);
        EsempioApprendimentoIva e=new EsempioApprendimentoIva();
        e.setDocumentoId(id); e.setVersioneRevisione(hashInt(fingerprint)); e.setNumeroRiga(0); e.setVersioneEsempio(1);
        e.setFingerprint(fingerprint); e.setSnapshotHash(snapshotHash); e.setPatternKey(sha256("CAMPIONE_T3"));
        e.setNumeroDocumento(d.getNumeroDocumento()); e.setDataDocumento(d.getDataDocumento()); e.setDirezione(ruolo);
        e.setTipoDocumento("T3"); e.setNatura(n5?"N5":"ND");
        e.setTarga(selected==null?primo(root,"targa","Targa","numeroTarga","vehiclePlate"):selected.getTarga());
        e.setVin(selected==null?primo(root,"vin","VIN","numeroTelaio","NumeroTelaio"):selected.getNumeroTelaio());
        e.setVeicoloId(vehicleId); e.setIntestatarioPratica(ruolo); e.setCategoria("CAMPIONE_T3");
        e.setRegimeVeicolo("NON_APPLICATO"); e.setTrattamento(trattamento); e.setClassificazione(classificazione);
        e.setMotivazione(motivazione); e.setConfidenza(BigDecimal.ONE); e.setRevisore("admin"); e.setConfermatoIl(Instant.now());
        e.setFeatureJson(feature);
        EsempioApprendimentoIva saved=esempi.saveAndFlush(e);
        return Map.of("esempioId",saved.getId(),"origine","CAMPIONE_T3","revisore","admin","applicato",false,
            "idempotente",false,"nessunaValidazioneFiscale",true,"nessunaLiquidazione",true);
    }

    private Long longValue(Object value){try{return value==null?null:Long.valueOf(value.toString());}catch(Exception e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Identificativo veicolo non valido.");}}
    private String sha256(String value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
    private int hashInt(String value){return (int)(Long.parseLong(value.substring(0,8),16)&0x7fffffffL);}

    private boolean ammesso(DocumentoAmministrativo d) {
        return d.getTipo()==DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO
            || d.getTipo()==DocumentoAmministrativo.Tipo.FATTURA_VENDITA
            || d.getTipo()==DocumentoAmministrativo.Tipo.ATTO_ACQUISTO
            || d.getTipo()==DocumentoAmministrativo.Tipo.ATTO_VENDITA;
    }
    private DocumentoAmministrativo documento(Long id) {
        return documenti.findById(id).filter(this::ammesso).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND,"Documento campione non trovato o fuori perimetro"));
    }
    private JsonNode snapshot(DocumentoAmministrativo d) {
        try { return d.getDatiEstratti()==null?mapper.createObjectNode():mapper.readTree(d.getDatiEstratti()); }
        catch(Exception e){ throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Snapshot XML non leggibile"); }
    }
    private void validaPeriodo(LocalDate dal, LocalDate al) {
        if(dal==null||al==null||al.isBefore(dal)||dal.plusYears(1).isBefore(al))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Periodo non valido (massimo 12 mesi)");
    }
    private void raccogliDettaglioLinee(JsonNode node,List<JsonNode> out) {
        if(node==null)return;
        Set<String> viste=new HashSet<>();
        out.forEach(r->viste.add(firmaRiga(r)));
        // ImportazionePreview serializza le righe normalizzate nella chiave root "righe".
        // Le righe XML complete restano un fallback; la firma semantica evita duplicazioni.
        JsonNode normalized=node.path("righe");
        if(normalized.isArray())normalized.forEach(r->{if(viste.add(firmaRiga(r)))out.add(r);});
        raccogliDettaglioLinee(node,out,viste);
    }
    private void raccogliDettaglioLinee(JsonNode node,List<JsonNode> out,Set<String> viste) {
        if(node==null)return;
        if(node.isObject()){
            Iterator<Map.Entry<String,JsonNode>> it=node.fields();
            while(it.hasNext()){Map.Entry<String,JsonNode> e=it.next();
                if(e.getKey().equalsIgnoreCase("righe")||e.getKey().equalsIgnoreCase("DettaglioLinee")||e.getKey().equalsIgnoreCase("dettaglioLinee")){
                    if(e.getValue().isArray())e.getValue().forEach(r->{if(viste.add(firmaRiga(r)))out.add(r);});
                    else if(e.getValue().isObject()&&viste.add(firmaRiga(e.getValue())))out.add(e.getValue());
                } else raccogliDettaglioLinee(e.getValue(),out,viste);
            }
        } else if(node.isArray())node.forEach(n->raccogliDettaglioLinee(n,out,viste));
    }
    private String firmaRiga(JsonNode row) {
        String numero=valoreDiretto(row,"numero","numeroLinea","NumeroLinea");
        String descrizione=normalizza(valoreDiretto(row,"descrizione","Descrizione"));
        String quantita=decimalKey(decimalDiretto(row,"quantita","Quantita"));
        String prezzoUnitario=decimalKey(decimalDiretto(row,"prezzoUnitario","PrezzoUnitario"));
        String prezzoTotale=decimalKey(decimalDiretto(row,"prezzoTotale","PrezzoTotale"));
        String aliquota=decimalKey(decimalDiretto(row,"aliquotaIva","AliquotaIVA"));
        String imponibile=decimalKey(decimalDiretto(row,"imponibile","ImponibileImporto"));
        String imposta=decimalKey(decimalDiretto(row,"imposta","Imposta"));
        String natura=normalizzaNatura(valoreDiretto(row,"natura","Natura"));
        String semantic=String.join("|",Objects.toString(numero,""),descrizione,quantita,prezzoUnitario,
            prezzoTotale,aliquota,imponibile,imposta,natura);
        if(semantic.replace("|","").isBlank())return row.toString();
        return semantic;
    }
    /**
     * Unica fonte canonica dei riepiloghi IVA: preferisce la proiezione normalizzata
     * dell'importazione e usa i nodi XML soltanto come fallback. Non attraversa
     * ricorsivamente l'intero snapshot: dettagli, audit e copie diagnostiche non
     * possono diventare nuove righe fiscali.
     */
    private JsonNode fonteRiepiloghi(JsonNode root) {
        // La rappresentazione XML originale è la fonte probatoria; le proiezioni
        // riepiloghiIva sono fallback e non devono duplicare/mascherare l'XML.
        return primaArrayNonVuoto(
            root.path("campiDocumento").path("datiBeniServiziCompleti").path("DatiRiepilogo"),
            root.path("campiDocumento").path("datiBeniServiziCompleti").path("datiRiepilogo"),
            trovaArrayDatiRiepilogo(root.path("campiDocumento").path("xmlCompleto")),
            trovaArrayDatiRiepilogo(root.path("xmlCompleto")),
            root.path("campiDocumento").path("riepiloghiIva"),
            root.path("riepiloghiIva"),
            trovaArrayDatiRiepilogo(root)
        );
    }

    private boolean riepiloghiInConflitto(JsonNode root) {
        JsonNode source=fonteRiepiloghi(root);
        if(source==null||!source.isArray())return false;
        Map<String,String> values=new HashMap<>();
        for(JsonNode row:source) {
            if(row==null||!row.isObject())continue;
            String key=normalizzaNatura(valoreDiretto(row,"natura","Natura"))+"|"
                +decimalKey(decimalDiretto(row,"aliquotaIva","AliquotaIVA","aliquota","Aliquota"))+"|"
                +normalizzaNatura(valoreDiretto(row,"esigibilitaIva","EsigibilitaIVA"));
            String amount=decimalKey(decimalDiretto(row,"imponibile","ImponibileImporto"))+"|"
                +decimalKey(decimalDiretto(row,"imposta","Imposta"));
            String previous=values.putIfAbsent(key,amount);
            if(previous!=null&&!previous.equals(amount))return true;
        }
        return false;
    }

    private List<JsonNode> raccogliRiepiloghi(JsonNode root) {
        JsonNode source=fonteRiepiloghi(root);
        if (source == null || !source.isArray()) return List.of();
        LinkedHashMap<String,JsonNode> canonical = new LinkedHashMap<>();
        for (JsonNode row : source) {
            if (row == null || !row.isObject()) continue;
            // Il riepilogo FatturaPA è aggregato per Natura, aliquota ed esigibilità.
            // Imponibile/imposta non fanno parte della chiave: le copie normalizzate
            // dello stesso riepilogo non devono generare righe fiscali aggiuntive.
            String semantic = normalizzaNatura(valoreDiretto(row,"natura","Natura")) + "|"
                + decimalKey(decimalDiretto(row,"aliquotaIva","AliquotaIVA","aliquota","Aliquota")) + "|"
                + normalizzaNatura(valoreDiretto(row,"esigibilitaIva","EsigibilitaIVA"));
            canonical.putIfAbsent(semantic, row);
        }
        return new ArrayList<>(canonical.values());
    }

    private JsonNode primaArrayNonVuoto(JsonNode... candidates) {
        for (JsonNode candidate : candidates)
            if (candidate != null && candidate.isArray() && !candidate.isEmpty()) return candidate;
        return null;
    }

    /** Cerca esclusivamente un array con nome DatiRiepilogo, non oggetti che gli assomigliano. */
    private JsonNode trovaArrayDatiRiepilogo(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) return null;
        if (node.isObject()) {
            Iterator<Map.Entry<String,JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String,JsonNode> entry = fields.next();
                if (entry.getKey().equalsIgnoreCase("DatiRiepilogo")) {
                    if(entry.getValue().isArray()&&!entry.getValue().isEmpty())return entry.getValue();
                    // Nel mapping XML legacy un solo elemento ripetibile resta un oggetto, non un array.
                    if(entry.getValue().isObject())return mapper.createArrayNode().add(entry.getValue());
                }
            }
            Iterator<JsonNode> children = node.elements();
            while (children.hasNext()) {
                JsonNode found = trovaArrayDatiRiepilogo(children.next());
                if (found != null) return found;
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                JsonNode found = trovaArrayDatiRiepilogo(child);
                if (found != null) return found;
            }
        }
        return null;
    }
    private JsonNode campoDiretto(JsonNode node,String key) {
        if(node==null||!node.isObject())return null;
        Iterator<Map.Entry<String,JsonNode>> fields=node.fields();
        while(fields.hasNext()){Map.Entry<String,JsonNode> entry=fields.next();if(entry.getKey().equalsIgnoreCase(key))return entry.getValue();}
        return null;
    }
    private String valoreDiretto(JsonNode node,String... keys) {
        for(String key:keys) {
            JsonNode value=campoDiretto(node,key);
            if(value!=null&&!value.isNull()&&!value.asText().isBlank())return value.asText().trim();
        }
        return null;
    }
    private BigDecimal decimalDiretto(JsonNode node,String... keys) {
        String raw=valoreDiretto(node,keys);
        if(raw==null)return null;
        try{return new BigDecimal(raw.replace(",",".").trim());}catch(Exception e){return null;}
    }
    private JsonNode findValueIgnoreCase(JsonNode node,String key) {
        if(node==null)return null;
        if(node.isObject()) {
            Iterator<Map.Entry<String,JsonNode>> fields=node.fields();
            while(fields.hasNext()){Map.Entry<String,JsonNode> entry=fields.next();if(entry.getKey().equalsIgnoreCase(key))return entry.getValue();}
            Iterator<JsonNode> children=node.elements();while(children.hasNext()){JsonNode found=findValueIgnoreCase(children.next(),key);if(found!=null)return found;}
        } else if(node.isArray())for(JsonNode child:node){JsonNode found=findValueIgnoreCase(child,key);if(found!=null)return found;}
        return null;
    }
    private BigDecimal decimal(JsonNode node,String... keys) {
        String raw=primo(node,keys);
        if(raw==null)return null;
        try{return new BigDecimal(raw.replace(",",".").trim());}catch(Exception e){return null;}
    }
    private String decimalKey(BigDecimal value) {
        return value==null?"":value.stripTrailingZeros().toPlainString();
    }
    private boolean richiedeVerifica(DocumentoAmministrativo d,JsonNode root) {
        if(ruolo(d,root).equals("DA_CONFERMARE"))return true;
        JsonNode avvisi=root.findValue("avvisi");
        if(avvisi!=null&&avvisi.isArray()&&!avvisi.isEmpty())return true;
        JsonNode quadratura=root.findValue("quadraturaIva");
        return quadratura!=null&&quadratura.isObject()
            &&quadratura.has("coerente")&&!quadratura.path("coerente").asBoolean();
    }
    private int contaRigheSnapshot(JsonNode root) {
        List<JsonNode> rows=new ArrayList<>();raccogliDettaglioLinee(root,rows);return rows.size();
    }
    private List<String> criteriRappresentativita(DocumentoAmministrativo d,JsonNode root) {
        List<String> reasons=new ArrayList<>();
        if(contieneN5(root))reasons.add("NATURA_N5");
        if(primo(root,"targa","Targa","numeroTarga","vehiclePlate","vin","VIN","numeroTelaio")!=null)reasons.add("VEICOLO_IDENTIFICABILE");
        if(raccogliRiepiloghi(root).size()>1)reasons.add("PIU_RIEPILOGHI_IVA");
        if(contaRigheSnapshot(root)>1)reasons.add("PIU_RIGHE_XML");
        if(d.getTipo()==DocumentoAmministrativo.Tipo.ATTO_ACQUISTO||d.getTipo()==DocumentoAmministrativo.Tipo.ATTO_VENDITA)reasons.add("ATTO_VEICOLO");
        return reasons;
    }
    private JsonNode primaArray(JsonNode root,String... keys){for(String k:keys){JsonNode n=root.path(k);if(n.isArray())return n;}return mapper.createArrayNode();}
    private String primo(JsonNode root,String... keys){for(String k:keys){JsonNode n=findValueIgnoreCase(root,k);if(n!=null&&!n.isNull()&&!n.asText().isBlank())return n.asText().trim();}return null;}
    private List<Auto> candidati(String targa,String vin){
        return candidatiNormalizzati(targa==null?Set.of():Set.of(normalizzaTarga(targa)),
            vin==null?Set.of():Set.of(normalizzaVin(vin)));
    }

    /** Resolver condiviso: normalizza sia le evidenze estratte sia i valori persistiti nel DB. */
    private List<Auto> candidatiNormalizzati(Set<String> plates,Set<String> vins) {
        Map<Long,Auto> found=new LinkedHashMap<>();
        for(String plate:plates)if(!plate.isBlank())
            auto.findByTargaIgnoreCase(plate).ifPresent(a->found.put(a.getId(),a));
        for(String chassis:vins)if(!chassis.isBlank())
            auto.findByNumeroTelaioIgnoreCase(chassis).ifPresent(a->found.put(a.getId(),a));
        // Il fallback confronta valori canonici per intercettare targhe/telai legacy
        // memorizzati con spazi, trattini o separatori non uniformi.
        for(Auto candidate:auto.findAll()) {
            String storedPlate=normalizzaTarga(candidate.getTarga());
            String storedVin=normalizzaVin(candidate.getNumeroTelaio());
            if(plates.contains(storedPlate)||vins.contains(storedVin))
                found.put(candidate.getId(),candidate);
        }
        return new ArrayList<>(found.values());
    }

    /** Estrae identificativi da tutte le proiezioni snapshot/XML e interroga i veicoli esclusivamente in lettura. */
    private VehicleEvidence veicoloEvidence(DocumentoAmministrativo d,JsonNode root) {
        LinkedHashSet<String> plates=new LinkedHashSet<>(), vins=new LinkedHashSet<>(), sources=new LinkedHashSet<>();
        if(d.getDescrizione()!=null&&!d.getDescrizione().isBlank()){
            estraiIdentificativi(d.getDescrizione(),plates,vins);sources.add("DESCRIZIONE_DOCUMENTO");
        }
        raccogliIdentificativiSnapshot(root,plates,vins,sources);
        Map<Long,Auto> matches=new LinkedHashMap<>();
        for(Auto candidate:candidatiNormalizzati(plates,vins))matches.put(candidate.getId(),candidate);
        return new VehicleEvidence(List.copyOf(plates),List.copyOf(vins),List.copyOf(matches.values()),sources);
    }
    private void raccogliIdentificativiSnapshot(JsonNode node,Set<String> plates,Set<String> vins,Set<String> sources) {
        if(node==null||node.isNull())return;
        if(node.isValueNode()&&node.isTextual()) {
            int before=plates.size()+vins.size();estraiIdentificativi(node.asText(),plates,vins);
            if(before<plates.size()+vins.size())sources.add("SNAPSHOT_XML_O_LEGACY");
        } else if(node.isObject()) {
            Iterator<Map.Entry<String,JsonNode>> it=node.fields();
            while(it.hasNext()){
                Map.Entry<String,JsonNode> e=it.next();String key=e.getKey().toLowerCase(Locale.ROOT);
                if(e.getValue().isValueNode()&&Set.of("targa","numerotarga","vehicleplate","vin","telaio","numerotelaio","chassisnumber").contains(key)) {
                    String raw=e.getValue().asText();
                    if(Set.of("targa","numerotarga","vehicleplate").contains(key)) {
                        String plate=normalizzaTarga(raw);if(!plate.isBlank()&&plate.length()>=5&&plate.length()<=15)plates.add(plate);
                    } else {String chassis=normalizzaVin(raw);if(chassis.length()==17)vins.add(chassis);}
                    sources.add("CAMPO_VEICOLO_STRUTTURATO");
                }
                raccogliIdentificativiSnapshot(e.getValue(),plates,vins,sources);
            }
        } else if(node.isArray())node.forEach(v->raccogliIdentificativiSnapshot(v,plates,vins,sources));
    }
    private void estraiIdentificativi(String text,Set<String> plates,Set<String> vins) {
        if(text==null||text.isBlank())return;
        java.util.regex.Matcher pm=TARGA_TESTO.matcher(text);
        while(pm.find()){String p=normalizzaTarga(pm.group());if(!p.isBlank())plates.add(p);}
        java.util.regex.Matcher vm=VIN_TESTO.matcher(text);
        while(vm.find()){String v=normalizzaVin(vm.group());if(!v.isBlank())vins.add(v);}
    }
    private String normalizzaTarga(String value){return value==null?"":value.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]","");}
    private String normalizzaVin(String value){return value==null?"":value.toUpperCase(Locale.ROOT).replaceAll("[^A-HJ-NPR-Z0-9]","");}
    private void appendDescrizioniSnapshot(JsonNode node,StringBuilder out,Set<String> seen) {
        if(node==null||node.isNull())return;
        if(node.isObject()) {
            Iterator<Map.Entry<String,JsonNode>> it=node.fields();
            while(it.hasNext()) {
                Map.Entry<String,JsonNode> e=it.next();String key=e.getKey().toLowerCase(Locale.ROOT);
                if(Set.of("descrizione","causale","tipopratica","descrizioneriga","testo","testoocr","ocr",
                        "contenutotesto","xmlcompleto","xmloriginale","contenutoxml","rawxml","descrizionepratica").contains(key)
                        &&e.getValue().isValueNode()) {
                    appendTestoEvidenza(e.getValue().asText(),out,seen);
                }
                appendDescrizioniSnapshot(e.getValue(),out,seen);
            }
        } else if(node.isArray())node.forEach(v->appendDescrizioniSnapshot(v,out,seen));
        else if(node.isTextual()) {
            String value=node.asText().trim();
            if(value.startsWith("{")||value.startsWith("[")||value.startsWith("<"))
                appendTestoEvidenza(value,out,seen);
        }
    }
    /** Decodifica JSON legacy annidati e legge dall'XML solo nodi descrittivi/intestatario, mai l'intero payload. */
    private void appendTestoEvidenza(String value,StringBuilder out,Set<String> seen) {
        if(value==null||value.isBlank()||!seen.add(value))return;
        String trimmed=value.trim();
        if(trimmed.startsWith("{")||trimmed.startsWith("[")) {
            try { appendDescrizioniSnapshot(mapper.readTree(trimmed),out,seen); return; }
            catch(Exception ignored) { /* continua con l'eventuale contenuto testuale */ }
        }
        if(trimmed.startsWith("<")) {
            Pattern xmlText=Pattern.compile("(?is)<(?:[A-Za-z0-9_]+:)?(Descrizione|Causale|TipoPratica|Testo|TestoOCR|Intestatario|Proprietario|IntestatoA|IntestataA)\\b[^>]*>(.*?)</(?:[A-Za-z0-9_]+:)?\\1\\s*>");
            java.util.regex.Matcher matcher=xmlText.matcher(trimmed);
            while(matcher.find()) {
                String text=matcher.group(2).replaceAll("(?is)<[^>]+>"," ")
                    .replace("&amp;","&").replace("&lt;","<").replace("&gt;",">")
                    .replace("&quot;","\\\"").replace("&apos;","'");
                if(!text.isBlank()) {
                    String tag=matcher.group(1);
                    if(Set.of("Intestatario","Proprietario","IntestatoA","IntestataA").contains(tag))
                        out.append(' ').append(tag).append(": ").append(text);
                    else out.append(' ').append(text);
                }
            }
            return;
        }
        out.append(' ').append(value);
    }
    private boolean descrizioniSnapshotPresenti(JsonNode root) {
        StringBuilder out=new StringBuilder();appendDescrizioniSnapshot(root,out,new HashSet<>());
        return !out.toString().isBlank();
    }
    private Map<String,Object> autoView(Auto a){
        Map<String,Object> view=new LinkedHashMap<>();
        view.put("id",a.getId());
        view.put("targa",Objects.toString(a.getTarga(),""));
        view.put("vin",Objects.toString(a.getNumeroTelaio(),""));
        view.put("marca",Objects.toString(a.getMarca(),""));
        view.put("modello",Objects.toString(a.getModello(),""));
        view.put("regimeIva","NON_CLASSIFICATO_DA_CONFERMARE");
        view.put("regimeIvaConfermato",false);
        return view;
    }
    private String ruolo(DocumentoAmministrativo d,JsonNode root){
        if(praticheTrasferimento(d,root)) {
            IntestatarioEvidence holder=intestatarioEvidence(d,root);
            return holder.conflitto()||holder.ruolo()==null?"DA_CONFERMARE":holder.ruolo();
        }
        JsonNode cedente=root.findValue("cedentePrestatore");
        if(cedente==null)cedente=root.findValue("CedentePrestatore");
        JsonNode cessionario=root.findValue("cessionarioCommittente");
        if(cessionario==null)cessionario=root.findValue("CessionarioCommittente");
        boolean mcCedente=corrispondeMc(cedente), mcCessionario=corrispondeMc(cessionario);
        IntestatarioEvidence holder=intestatarioEvidence(d,root);
        if(holder.conflitto())return "DA_CONFERMARE";
        if(holder.ruolo()!=null)return holder.ruolo();
        if(d.getAnagrafica()!=null&&d.getAnagrafica().getRuolo()!=null) {
            switch(d.getAnagrafica().getRuolo()) {
                case CLIENTE -> { return "VENDITA"; }
                case FORNITORE -> { return "ACQUISTO"; }
                case ENTRAMBI, ALTRO -> { return "DA_CONFERMARE"; }
            }
        }
        if(mcCedente&&mcCessionario)return "DA_CONFERMARE";
        if(mcCedente)return "VENDITA";
        if(mcCessionario)return "ACQUISTO";
        if(d.getTipo()==DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO
                ||d.getTipo()==DocumentoAmministrativo.Tipo.ATTO_ACQUISTO)return "ACQUISTO";
        if(d.getTipo()==DocumentoAmministrativo.Tipo.FATTURA_VENDITA
                ||d.getTipo()==DocumentoAmministrativo.Tipo.ATTO_VENDITA)return "VENDITA";
        return "DA_CONFERMARE";
    }

    private boolean praticheTrasferimento(DocumentoAmministrativo d,JsonNode root) {
        List<String> nature=raccogliRiepiloghi(root).stream()
            .map(r->Objects.toString(valoreDiretto(r,"natura","Natura"),"")).toList();
        return "PRATICHE_TRASFERIMENTO".equals(ClassificazioneEconomicaPreview.classificaDocumento(
            fornitoreDocumento(d,root),descrizioniDocumento(d,root),nature).categoria());
    }

    private IntestatarioEvidence intestatarioEvidence(DocumentoAmministrativo d,JsonNode root) {
        LinkedHashMap<String,String> names=new LinkedHashMap<>();
        LinkedHashSet<String> sources=new LinkedHashSet<>();
        List<String> keys=List.of("intestatario","intestatarioVeicolo","intestatarioPratica","proprietario",
            "proprietarioVeicolo","denominazioneIntestatario","soggettoIntestatario","clienteIntestatario",
            "intestatoA","intestataA","proprietarioAttuale","intestatarioNuovo");
        for(String key:keys)collectNamedValues(root,key,names,sources);
        String text=descrizioniDocumento(d,root);
        Pattern pattern=Pattern.compile("(?i)\\b(INTESTATARIO(?:\\s+(?:DEL\\s+)?VEICOLO)?|PROPRIETARIO(?:\\s+(?:DEL\\s+)?VEICOLO)?|INTESTATO\\s+A|INTESTATA\\s+A|INTESTAZIONE\\s+A|CLIENTE\\s+INTESTATARIO)\\s*[:=\\-]\\s*([^;|\\n,]+?)(?=\\s+[A-Z]{2}\\d{3}[A-Z]{2}\\b|\\s+[A-HJ-NPR-Z0-9]{17}\\b|[;|,\\n]|$)");
        java.util.regex.Matcher matcher=pattern.matcher(text);
        LinkedHashMap<String,String> descrizioniPerEtichetta=new LinkedHashMap<>();
        while(matcher.find()) {
            String label=normalizza(matcher.group(1));
            String name=pulisciIntestatario(matcher.group(2));
            if(!name.isBlank())descrizioniPerEtichetta.putIfAbsent(label,name);
        }
        if(!descrizioniPerEtichetta.isEmpty())sources.add("DESCRIZIONE_ETICHETTATA");
        descrizioniPerEtichetta.values().forEach(name->names.putIfAbsent(normalizza(name),name));

        // Formato gestionale: "Vei. <targa> Pr.: <numero>/<anno> <intestatario>".
        // La cattura si ferma al delimitatore del campo successivo; il nominativo
        // viene usato solo per la classificazione e non viene mai esposto in diagnostica.
        Pattern vehiclePractice=Pattern.compile("(?i)\\b(?:VEICOLO|VEI\\.?)(?:\\s*[:#-])?\\s*"
            +"([A-Z]{2}[\\s.-]*[0-9]{3}[\\s.-]*[A-Z]{2})\\s*(?:[,;|:/-]\\s*)?"
            +"(?:PRATICA|PR\\.?)(?:\\s*(?:N(?:UMERO)?\\.?|NO\\.?|N°))?\\s*[:=#.-]?\\s*"
            +"[0-9]{1,8}\\s*[/.-]\\s*[0-9]{2,4}\\s*(?:[,;|:/-]\\s*)?(.+?)"
            +"(?=\\s+(?:[A-Z]{2}[\\s.-]*[0-9]{3}[\\s.-]*[A-Z]{2}|[A-HJ-NPR-Z0-9]{17}|"
            +"PRATICA\\s+(?:TRASFERIMENTO|ACQUISTO)|VEICOLO\\s*[:]|VEI\\.?\\s+)|[;|\\n]|$)");
        java.util.regex.Matcher vehiclePracticeMatcher=vehiclePractice.matcher(text);
        while(vehiclePracticeMatcher.find()) {
            String name=pulisciIntestatario(vehiclePracticeMatcher.group(2));
            if(!name.isBlank()) {
                names.putIfAbsent(normalizza(name),name);
                sources.add("PATTERN_VEICOLO_PRATICA");
            }
        }
        collectLinkedAnagrafica(root,names,sources);
        if(d.getAnagrafica()!=null&&(d.getAnagrafica().getRuolo()==com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa.Ruolo.CLIENTE
                ||d.getAnagrafica().getRuolo()==com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa.Ruolo.ENTRAMBI)) {
            String name=d.getAnagrafica().getDenominazione();
            name=pulisciIntestatario(name);
            if(name!=null&&!name.isBlank()){names.putIfAbsent(normalizza(name),name);sources.add("ANAGRAFICA_CLIENTE");}
        } else if(d.getAnagrafica()!=null&&corrispondeMcDenominazione(d.getAnagrafica().getDenominazione())) {
            String name=pulisciIntestatario(d.getAnagrafica().getDenominazione());
            names.putIfAbsent(normalizza(name),name);
            sources.add("ANAGRAFICA_M_C");
        }
        boolean conflict=names.size()>1;
        String role=null;
        if(!conflict&&!names.isEmpty())role=corrispondeMcDenominazione(names.values().iterator().next())?"ACQUISTO":"VENDITA";
        return new IntestatarioEvidence(role,names.isEmpty()?"ASSENTE":conflict?"CONFLITTUALE":"RILEVATO",
            new ArrayList<>(sources),conflict);
    }

    private void collectLinkedAnagrafica(JsonNode node,Map<String,String> names,Set<String> sources) {
        if(node==null||node.isNull())return;
        if(node.isObject()) {
            Iterator<Map.Entry<String,JsonNode>> it=node.fields();
            while(it.hasNext()) {
                Map.Entry<String,JsonNode> e=it.next();
                String key=e.getKey().toLowerCase(Locale.ROOT);
                if(Set.of("anagraficacollegata","intestatarioanagrafica").contains(key)
                        &&e.getValue().isObject()) {
                    JsonNode linked=e.getValue();
                    String role=normalizza(primo(linked,"ruolo","tipoRuolo"));
                    String name=pulisciIntestatario(primo(linked,"denominazione","ragioneSociale","nome"));
                    if(!name.isBlank()&&("CLIENTE".equals(role)||"INTESTATARIO".equals(role))) {
                        names.putIfAbsent(normalizza(name),name);sources.add("ANAGRAFICA_COLLEGATA_SNAPSHOT");
                    }
                }
                collectLinkedAnagrafica(e.getValue(),names,sources);
            }
        } else if(node.isArray())node.forEach(v->collectLinkedAnagrafica(v,names,sources));
    }

    private String pulisciIntestatario(String value) {
        if(value==null)return "";
        return value.replaceAll("(?i)\\b[A-Z]{2}[\\s.-]*\\d{3}[\\s.-]*[A-Z]{2}\\b","")
            .replaceAll("(?i)\\b[A-HJ-NPR-Z0-9]{17}\\b","")
            .replaceAll("(?i)\\b(?:VIN|TELAIO|TARGA)\\b","")
            .replaceAll("(?i)^[\\s,;|:/#.-]+|[\\s,;|:/#.-]+$","")
            .replaceAll("\\s+"," ").trim();
    }

    private void collectNamedValues(JsonNode node,String key,Map<String,String> names,Set<String> sources) {
        if(node==null||node.isNull())return;
        if(node.isObject()) {
            Iterator<Map.Entry<String,JsonNode>> fields=node.fields();
            while(fields.hasNext()) {
                Map.Entry<String,JsonNode> entry=fields.next();
                if(entry.getKey().equalsIgnoreCase(key)&&entry.getValue().isValueNode()) {
                    String value=pulisciIntestatario(entry.getValue().asText());
                    if(!value.isBlank()){names.putIfAbsent(normalizza(value),value);sources.add("SNAPSHOT_STRUTTURATO");}
                } else collectNamedValues(entry.getValue(),key,names,sources);
            }
        } else if(node.isArray())for(JsonNode child:node)collectNamedValues(child,key,names,sources);
    }
    private boolean regimeVeicoloOrdinarioConfermato(JsonNode root) {
        String regime=primo(root,"regimeIvaVeicolo","regimeVeicolo","regimeIva","regime");
        if(regime==null||!normalizza(regime).contains("ORDINARIO"))return false;
        JsonNode confermato=findValueIgnoreCase(root,"regimeIvaConfermato");
        if(confermato==null)confermato=findValueIgnoreCase(root,"regimeConfermato");
        return confermato!=null&&confermato.asBoolean(false);
    }
    private boolean intestatarioMCEsplicito(DocumentoAmministrativo d,JsonNode root) {
        IntestatarioEvidence holder=intestatarioEvidence(d,root);
        return !holder.conflitto()&&"ACQUISTO".equals(holder.ruolo());
    }
    private boolean corrispondeMcDenominazione(String value) {
        String denominazione=normalizza(value);
        return denominazione.contains("MCAUTO")||denominazione.contains("MCAUTOSNC");
    }
    private boolean corrispondeMc(JsonNode soggetto) {
        if(soggetto==null||soggetto.isMissingNode())return false;
        String piva=normalizza(primo(soggetto,"partitaIva","IdCodice"));
        String cf=normalizza(primo(soggetto,"codiceFiscale","CodiceFiscale"));
        String denominazione=normalizza(primo(soggetto,"denominazione","Denominazione"));
        return "02774460204".equals(piva)||"02774460204".equals(cf)
            ||corrispondeMcDenominazione(denominazione);
    }
    private String normalizza(String value) {
        return value==null?"":java.text.Normalizer.normalize(value.toUpperCase(Locale.ROOT),
            java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+","").replaceAll("[^A-Z0-9]","");
    }
    private boolean contieneN5(JsonNode root){
        if(root==null)return false;
        if(root.isObject()) {
            Iterator<Map.Entry<String,JsonNode>> fields=root.fields();
            while(fields.hasNext()) {
                Map.Entry<String,JsonNode> field=fields.next();
                if(field.getKey().equalsIgnoreCase("natura")&&field.getValue().isValueNode()
                        &&field.getValue().asText().trim().toUpperCase(Locale.ROOT).startsWith("N5"))return true;
                if(contieneN5(field.getValue()))return true;
            }
        } else if(root.isArray()) {
            for(JsonNode child:root)if(contieneN5(child))return true;
        }
        return false;
    }
    private BigDecimal valore(JsonNode root,String... keys){String v=primo(root,keys);try{return v==null?null:new BigDecimal(v.replace(',','.'));}catch(Exception e){return null;}}
}
