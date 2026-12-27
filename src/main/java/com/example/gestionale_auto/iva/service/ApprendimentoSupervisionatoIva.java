package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.iva.dto.RegolaClassificazioneIvaRequest;
import com.example.gestionale_auto.iva.model.EsempioApprendimentoIva;
import com.example.gestionale_auto.iva.model.RegolaClassificazioneIva;
import com.example.gestionale_auto.iva.repository.EsempioApprendimentoIvaRepository;
import com.example.gestionale_auto.iva.repository.RegolaClassificazioneIvaRepository;
import com.example.gestionale_auto.repository.AutoRepository;
import org.springframework.beans.factory.annotation.Autowired;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ApprendimentoSupervisionatoIva {
    private static final Set<String> STOP = Set.of("della","delle","dello","dalla","dalle","per","con","senza","come","che","del","dei","degli","una","uno","gli","alla","alle","nella","nelle","fattura","servizio","servizi","documento","riga");
    private final EsempioApprendimentoIvaRepository esempi;
    private final RegolaClassificazioneIvaRepository regole;
    private final ObjectMapper mapper;
    @Autowired(required=false) private AutoRepository autoRepository;

    @Value("${vecto.iva.apprendimento.utenti-autorizzati:}")
    private String utentiAutorizzati;
    @Value("${vecto.iva.regole.approvatore.username:}")
    private String approvatoreUsername;
    @Value("${vecto.iva.apprendimento.soglia-esempi:5}")
    private int sogliaEsempi;
    @Value("${vecto.iva.apprendimento.consistenza-minima:0.90}")
    private BigDecimal consistenzaMinima;

    @Transactional
    public int registraConferma(DocumentoAmministrativo documento, JsonNode root, JsonNode revisione, String reviewer) {
        if (!autorizzatoApprendimento(reviewer) || documento == null || root == null || revisione == null) return 0;
        if (documento.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO
                || !Set.of(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO, DocumentoAmministrativo.Tipo.FATTURA_VENDITA).contains(documento.getTipo())
                || esplicitamenteTest(documento, root) || !"CONFERMATA_STAGING".equals(revisione.path("stato").asText())) return 0;
        String direction = revisione.path("direzione").asText("");
        if (!Set.of("ACQUISTO","VENDITA").contains(direction)) return 0;
        int revisionVersion = revisione.path("numeroVersione").asInt(1);
        String snapshot = root.toString();
        String snapshotHash = sha256(snapshot);
        JsonNode summaries = root.path("riepiloghiIva");
        if (!summaries.isArray() || summaries.isEmpty()) summaries = root.path("campiDocumento").path("riepiloghiIva");
        JsonNode confirmedRows = revisione.path("righe");
        if (!summaries.isArray() || !confirmedRows.isArray()) return 0;
        String piva = pivaControparte(root,direction);
        String docType = root.path("campiDocumento").path("tipoDocumento").asText(root.path("tipoDocumentoXml").asText(""));
        int saved = 0;
        for (int i=0;i<confirmedRows.size() && i<summaries.size();i++) {
            JsonNode confirmed = confirmedRows.get(i), original = confirmed.path("xmlOriginale").isMissingNode()?summaries.get(i):confirmed.path("xmlOriginale");
            int rowNumber = confirmed.path("numeroRiga").asInt(i+1);
            if (esempi.existsByDocumentoIdAndVersioneRevisioneAndNumeroRiga(documento.getId(),revisionVersion,rowNumber)) continue;
            String nature=original.path("natura").asText("");
            BigDecimal rate=decimal(original.path("aliquotaIva"));
            String description=descrizioni(root,nature,rate);
            String normalized=normalizza(description);
            List<String> keywords=paroleChiave(normalized);
            String classification=confirmed.path("classificazione").asText("");
            String treatment=confirmed.path("trattamento").asText("");
            if (classification.isBlank() || treatment.isBlank() || "DA_VERIFICARE".equals(classification) || "DA_VERIFICARE".equals(treatment)) continue;
            String invoiceNumber=Objects.toString(documento.getNumeroDocumento(),"").trim();
            String pivaNormalizzata=Objects.toString(piva,"").replaceAll("\\s","");
            if(pivaNormalizzata.isBlank()||docType.isBlank()||invoiceNumber.isBlank()||documento.getDataDocumento()==null) continue;
            if(esempi.existsByPivaFornitoreAndTipoDocumentoAndNumeroDocumentoAndDataDocumentoAndNumeroRigaAndDocumentoIdNot(
                    pivaNormalizzata,docType,invoiceNumber,documento.getDataDocumento(),rowNumber,documento.getId())) continue;
            EsempioApprendimentoIva e=new EsempioApprendimentoIva();
            e.setDocumentoId(documento.getId()); e.setVersioneRevisione(revisionVersion); e.setNumeroRiga(rowNumber);
            e.setSnapshotHash(snapshotHash); e.setPivaFornitore(pivaNormalizzata.isBlank()?null:pivaNormalizzata); e.setNumeroDocumento(invoiceNumber);
            e.setDataDocumento(documento.getDataDocumento()); e.setDirezione(direction); e.setTipoDocumento(docType);
            e.setNatura(nature); e.setAliquota(rate); e.setDescrizioneNormalizzata(normalized);
            e.setParoleChiave(String.join(" ",keywords));
            JsonNode pre=root.path("prevalidazioneMargineN5");
            JsonNode vehicle=root.path("veicolo");
            e.setTarga(first(pre.path("targa").asText(""),vehicle.path("targa").asText(""),root.path("targa").asText("")));
            e.setVin(first(pre.path("vin").asText(""),pre.path("numeroTelaio").asText(""),vehicle.path("vin").asText(""),root.path("vin").asText("")));
            Long vehicleId=longValue(confirmed.path("veicoloId").asText(pre.path("veicoloId").asText("")));
            e.setVeicoloId(vehicleId);
            e.setRegimeVeicolo(classification.contains("MARGINE")?"MARGINE":treatment.equals("ORDINARIO")?"ORDINARIO":treatment);
            e.setIntestatarioPratica(first(root.path("intestatarioPratica").asText(""),root.path("campiDocumento").path("intestatarioPratica").asText(""),pre.path("intestatarioPratica").asText("")));
            e.setCategoria(categoriaEconomicaDocumento(documento, root));
            e.setTrattamento(treatment); e.setClassificazione(classification);
            e.setDetraibilita(decimal(confirmed.path("percentualeDetraibilita")));
            e.setMotivazione(first(revisione.path("motivo").asText(""),"Conferma supervisionata"));
            e.setConfidenza(BigDecimal.ONE); e.setRevisore(reviewer); e.setConfermatoIl(Instant.now());
            e.setPatternKey(patternKey(e)); e.setVersioneEsempio((int)esempi.countByPatternKey(e.getPatternKey())+1);
            Map<String,Object> feature=new LinkedHashMap<>();
            feature.put("pivaControparte",pivaNormalizzata); feature.put("direzione",direction); feature.put("tipoDocumento",docType);
            feature.put("natura",nature); feature.put("aliquota",rate); feature.put("descrizioneNormalizzata",normalized);
            feature.put("paroleChiave",keywords); feature.put("targa",e.getTarga()); feature.put("vin",e.getVin());
            feature.put("veicoloId",vehicleId); feature.put("regimeVeicolo",e.getRegimeVeicolo());
            feature.put("intestatarioPratica",e.getIntestatarioPratica()); feature.put("categoria",e.getCategoria());
            feature.put("trattamento",treatment); feature.put("classificazione",classification);
            feature.put("detraibilita",e.getDetraibilita()); feature.put("motivazione",e.getMotivazione());
            try { e.setFeatureJson(mapper.writeValueAsString(feature)); }
            catch(Exception ex){ throw new IllegalStateException("Impossibile serializzare esempio supervisionato",ex); }
            e.setFingerprint(sha256(documento.getId()+"|"+revisionVersion+"|"+rowNumber+"|"+snapshotHash+"|"+classification+"|"+treatment));
            esempi.save(e); saved++;
        }
        return saved;
    }

    @Transactional(readOnly=true)
    public List<EsempioApprendimentoIva> esempiRecenti(){
        return autorizzatoApprendimento(actor()) ? esempi.findTop500ByOrderByConfermatoIlDescIdDesc() : List.of();
    }

    public void richiediUtenteAutorizzato(){
        if(!autorizzatoApprendimento(actor()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Apprendimento supervisionato riservato agli username VECTO esplicitamente autorizzati.");
    }

    @Transactional(readOnly=true)
    public Map<String,Object> proposta(DocumentoAmministrativo documento, JsonNode root, JsonNode original, int rowIndex,
                                       List<RegolaClassificazioneIva> regoleAttive) {
        return proposta(documento,root,original,rowIndex,regoleAttive,esempiRecenti());
    }

    @Transactional(readOnly=true)
    public Map<String,Object> proposta(DocumentoAmministrativo documento, JsonNode root, JsonNode original, int rowIndex,
                                       List<RegolaClassificazioneIva> regoleAttive,List<EsempioApprendimentoIva> recent) {
        String direction=root.path("direzioneConfermata").asText(root.path("campiDocumento").path("direzioneSuggerita").asText(
            documento.getTipo()==DocumentoAmministrativo.Tipo.FATTURA_VENDITA?"VENDITA":"ACQUISTO"));
        String nature=original.path("natura").asText("");
        BigDecimal rate=decimal(original.path("aliquotaIva"));
        String type=root.path("campiDocumento").path("tipoDocumento").asText(root.path("tipoDocumentoXml").asText(""));
        String piva=Objects.toString(pivaControparte(root,direction),"").replaceAll("\\s","");
        String description=descrizioni(root,nature,rate);
        String normalized=normalizza(description);
        String category=categoriaEconomicaDocumento(documento, root);
        Set<String> keywords=new LinkedHashSet<>(paroleChiave(normalized));
        Long vehicleId=longValue(root.path("prevalidazioneMargineN5").path("veicoloId").asText(""));
        String practiceHolder=first(root.path("intestatarioPratica").asText(""),
            root.path("campiDocumento").path("intestatarioPratica").asText(""),
            root.path("prevalidazioneMargineN5").path("intestatarioPratica").asText(""));
        if(!autorizzatoApprendimento(actor())){
            return Map.of("stato","DISABILITATO","confidenza","BASSA",
                "spiegazione","Account VECTO non presente nella allowlist dell'apprendimento supervisionato.",
                "casiSimili",List.of(),"applicato",false);
        }
        recent=recent==null?List.of():recent;
        Map<String,Integer> learnedWeights=calcolaPesi(recent,piva,type,nature,rate,keywords,vehicleId,practiceHolder);
        List<Map<String,Object>> similar=new ArrayList<>();
        for(EsempioApprendimentoIva e:recent){
            int score=similarita(e,piva,type,nature,rate,keywords,vehicleId,practiceHolder,learnedWeights);
            if(score>=25){
                Map<String,Object> item=new LinkedHashMap<>();
                item.put("esempioId",e.getId()); item.put("similarita",score); item.put("categoria",e.getCategoria());
                item.put("trattamento",e.getTrattamento()); item.put("classificazione",e.getClassificazione());
                item.put("detraibilita",e.getDetraibilita()); item.put("motivazione",e.getMotivazione());
                item.put("intestatarioPratica",e.getIntestatarioPratica());
                item.put("revisore",e.getRevisore()); item.put("confermatoIl",e.getConfermatoIl());
                similar.add(item);
            }
        }
        similar.sort(Comparator.comparingInt(x->-((Number)x.get("similarita")).intValue()));
        if(similar.size()>3) similar=similar.subList(0,3);
        List<RegolaClassificazioneIva> matched=(regoleAttive==null?List.<RegolaClassificazioneIva>of():regoleAttive).stream()
            .filter(r->matchRule(r,documento,direction,type,nature,rate,piva,normalized,vehicleId)).toList();
        String status="ECCEZIONE", confidence="BASSA", reason="Nessuna regola approvata e nessun insieme coerente di casi simili.";
        Map<String,Object> proposal=new LinkedHashMap<>();
        if(matched.size()>1){status="CONFLITTO";reason="Più regole approvate corrispondono alla riga; serve revisione manuale.";}
        else if(matched.size()==1){
            RegolaClassificazioneIva rule=matched.get(0);
            List<EsempioApprendimentoIva> pattern=esempi.findByPatternKeyOrderByConfermatoIlAscIdAsc(patternKey(piva,direction,type,nature,rate,normalized,vehicleId,practiceHolder));
            long coherent=pattern.stream().filter(e->sameOutcome(e,rule.getTrattamento(),rule.getClassificazione(),rule.getPercentualeDetraibilita(),category)).count();
            boolean conflict=pattern.stream().anyMatch(e->!sameOutcome(e,rule.getTrattamento(),rule.getClassificazione(),rule.getPercentualeDetraibilita(),category));
            boolean vehicleRequired=rule.getClassificazione().contains("MARGINE");
            boolean vehicleOk=!vehicleRequired || (vehicleId!=null
                && autoRepository!=null && autoRepository.existsById(vehicleId)
                && root.path("prevalidazioneMargineN5").path("provenienzaVerificata").asBoolean(false)
                && root.path("prevalidazioneMargineN5").path("mancataDetrazioneDocumentata").asBoolean(false)
                && root.path("prevalidazioneMargineN5").path("riferimentoProva").asText("").length()>0);
            if(conflict){status="CONFLITTO";reason="La regola approvata è contraddetta da esempi supervisionati; non viene proposta come automatica.";}
            else if(coherent>=sogliaEsempi && vehicleOk){
                status="PROPOSTA";confidence="ALTA";reason="Regola attiva approvata e "+coherent+" esempi coerenti; requisiti documentali del veicolo verificati.";
                proposal.put("categoriaProposta",category);
                proposal.put("trattamentoProposto",rule.getTrattamento());proposal.put("regimeProposto",rule.getTrattamento());
                proposal.put("classificazioneProposta",rule.getClassificazione());
                proposal.put("detraibilitaProposta",rule.getPercentualeDetraibilita());proposal.put("regolaId",rule.getId());proposal.put("versioneRegola",rule.getVersione());
                proposal.put("veicoloIdProposto",rule.getVeicoloId());
            }else{
                status="ECCEZIONE";confidence="MEDIA";reason=vehicleOk?"Regola approvata presente ma pattern supervisionato sotto soglia ("+coherent+"/"+sogliaEsempi+").":"Regola margine senza collegamento/prova veicolo sufficiente.";
            }
        }else if(!similar.isEmpty()){
            Map<String,Long> outcomes=recent.stream().filter(e->similarita(e,piva,type,nature,rate,keywords,vehicleId,practiceHolder,learnedWeights)>=25)
                .collect(Collectors.groupingBy(this::outcomeKey,Collectors.counting()));
            if(outcomes.size()>1){status="CONFLITTO";reason="I casi simili contengono esiti diversi; classificazione sospesa.";}
            else {status="ECCEZIONE";confidence=similar.size()>=2?"MEDIA":"BASSA";reason="Casi simili disponibili, ma manca una regola attiva approvata: proposta non applicabile.";}
        }
        proposal.put("stato",status);proposal.put("confidenza",confidence);proposal.put("spiegazione",reason);
        proposal.put("casiSimili",similar);
        proposal.put("pesiSimilarita",learnedWeights);
        proposal.put("applicato",false);
        return proposal;
    }

    @Transactional(readOnly=true)
    public Map<String,Object> metriche() {
        List<EsempioApprendimentoIva> all=esempi.findAllByOrderByConfermatoIlAscIdAsc();
        Map<String,List<EsempioApprendimentoIva>> groups=all.stream().collect(Collectors.groupingBy(EsempioApprendimentoIva::getPatternKey));
        int predictions=0,correct=0,covered=0,exceptions=0;
        for(List<EsempioApprendimentoIva> group:groups.values()){
            group.sort(Comparator.comparing(EsempioApprendimentoIva::getConfermatoIl).thenComparing(EsempioApprendimentoIva::getId));
            Map<String,Integer> previous=new HashMap<>();
            for(EsempioApprendimentoIva e:group){
                if(!previous.isEmpty()){
                    predictions++;
                    String expected=previous.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
                    String actual=e.getCategoria();
                    if(Objects.equals(expected,actual)) correct++;
                }
                previous.merge(e.getCategoria(),1,Integer::sum);
            }
            if(group.size()>=sogliaEsempi) covered+=group.size();
            if(group.size()<sogliaEsempi || group.stream().map(EsempioApprendimentoIva::getClassificazione).distinct().count()>1) exceptions+=group.size();
        }
        Map<String,Object> result=new LinkedHashMap<>();
        result.put("esempiConfermati",all.size());result.put("pattern",groups.size());
        result.put("accuratezzaCategoriaStoricaPercentuale",predictions==0?null:BigDecimal.valueOf(correct*100.0/predictions).setScale(2,java.math.RoundingMode.HALF_UP));
        result.put("predizioniStoricheValutabili",predictions);result.put("coperturaPatternPercentuale",all.isEmpty()?BigDecimal.ZERO:BigDecimal.valueOf(covered*100.0/all.size()).setScale(2,java.math.RoundingMode.HALF_UP));
        result.put("eccezioni",exceptions);result.put("ultimiApprendimenti",all.stream().sorted(Comparator.comparing(EsempioApprendimentoIva::getConfermatoIl).reversed()).limit(10).map(e->Map.of(
            "id",e.getId(),"documentoId",e.getDocumentoId(),"riga",e.getNumeroRiga(),"categoria",Objects.toString(e.getCategoria(),""),"classificazione",e.getClassificazione(),"revisore",e.getRevisore(),"confermatoIl",e.getConfermatoIl(),"versioneEsempio",e.getVersioneEsempio())).toList());
        result.put("notaAccuratezza","Accuratezza storica prequentiale sui pattern già osservati; non è garanzia di correttezza fiscale né accuratezza su fatture future.");
        return result;
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> candidati() {
        Map<String,List<EsempioApprendimentoIva>> groups=esempi.findAllByOrderByConfermatoIlAscIdAsc().stream()
            .collect(Collectors.groupingBy(EsempioApprendimentoIva::getPatternKey));
        List<Map<String,Object>> result=new ArrayList<>();
        groups.forEach((key,group)->{
            Map<String,Long> outcomes=group.stream().collect(Collectors.groupingBy(this::outcomeKey,Collectors.counting()));
            long max=outcomes.values().stream().mapToLong(Long::longValue).max().orElse(0);
            BigDecimal consistency=group.isEmpty()?BigDecimal.ZERO:BigDecimal.valueOf(max).divide(BigDecimal.valueOf(group.size()),4,java.math.RoundingMode.HALF_UP);
            EsempioApprendimentoIva first=esempioMaggioritario(group);
            String candidateVersion=sha256(group.stream().map(e->e.getFingerprint()).sorted().collect(Collectors.joining("|")));
            boolean vehicleSpecificMargin=first.getClassificazione().contains("MARGINE")
                && first.getVeicoloId()!=null && "MARGINE".equals(first.getRegimeVeicolo())
                && first.getDetraibilita()!=null && first.getDetraibilita().compareTo(BigDecimal.ZERO)==0;
            boolean supportedOrdinary=!Objects.toString(first.getNatura(),"").startsWith("N5")
                && !first.getClassificazione().contains("MARGINE");
            boolean promotable=group.size()>=sogliaEsempi && consistency.compareTo(consistenzaMinima)>=0
                && (supportedOrdinary || vehicleSpecificMargin);
            Map<String,Object> item=new LinkedHashMap<>();
            item.put("patternKey",key);item.put("versioneCandidata",candidateVersion);item.put("esempi",group.size());
            item.put("coerenza",consistency);item.put("esiti",outcomes);item.put("promozionabile",promotable);
            item.put("fornitorePiva",first.getPivaFornitore());item.put("tipoDocumento",first.getTipoDocumento());
            item.put("natura",first.getNatura());item.put("aliquota",first.getAliquota());item.put("paroleChiave",first.getParoleChiave());
            item.put("intestatarioPratica",first.getIntestatarioPratica());item.put("veicoloId",first.getVeicoloId());
            item.put("trattamento",first.getTrattamento());item.put("classificazione",first.getClassificazione());
            result.add(item);
        });
        result.sort(Comparator.comparingInt(x->-((Number)x.get("esempi")).intValue()));
        return result;
    }

    public record PromozioneCandidata(RegolaClassificazioneIvaRequest regola,String versione,int esempi,BigDecimal coerenza) {}

    @Transactional(readOnly=true)
    public PromozioneCandidata candidatoRegola(String patternKey,String versioneAttesa,String conferma) {
        String actor=actor();
        if(approvatoreUsername==null||approvatoreUsername.isBlank()||!actor.equalsIgnoreCase(approvatoreUsername.trim()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Promozione candidati disabilitata: approvatore configurato non corrispondente.");
        if(!"PROMUOVI REGOLA CANDIDATA".equals(conferma)) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Conferma esplicita richiesta.");
        List<EsempioApprendimentoIva> group=esempi.findByPatternKeyOrderByConfermatoIlAscIdAsc(patternKey);
        String versioneCorrente=sha256(group.stream().map(e->e.getFingerprint()).sorted().collect(Collectors.joining("|")));
        if(versioneAttesa==null||!versioneCorrente.equals(versioneAttesa))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"La versione del candidato è cambiata: ricaricare candidati e anteprima impatto.");
        if(group.size()<sogliaEsempi) throw new ResponseStatusException(HttpStatus.CONFLICT,"Soglia esempi non raggiunta.");
        Map<String,Long> outcomes=group.stream().collect(Collectors.groupingBy(this::outcomeKey,Collectors.counting()));
        long max=outcomes.values().stream().mapToLong(Long::longValue).max().orElse(0);
        BigDecimal consistency=BigDecimal.valueOf(max).divide(BigDecimal.valueOf(group.size()),4,java.math.RoundingMode.HALF_UP);
        if(consistency.compareTo(consistenzaMinima)<0) throw new ResponseStatusException(HttpStatus.CONFLICT,"Esempi non coerenti: candidato non promuovibile.");
        EsempioApprendimentoIva e=esempioMaggioritario(group);
        boolean vehicleSpecificMargin=e.getClassificazione().contains("MARGINE") && e.getVeicoloId()!=null
            && "MARGINE".equals(e.getRegimeVeicolo()) && e.getDetraibilita()!=null
            && e.getDetraibilita().compareTo(BigDecimal.ZERO)==0;
        if((Objects.toString(e.getNatura(),"").startsWith("N5")||e.getClassificazione().contains("MARGINE"))&&!vehicleSpecificMargin)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"N5/margine promuovibile soltanto con pattern univoco collegato a un veicolo e detraibilità 0%.");
        String keyword=paroleChiave(e.getDescrizioneNormalizzata()).stream().filter(x->x.length()>=4).findFirst().orElse(null);
        RegolaClassificazioneIvaRequest request=new RegolaClassificazioneIvaRequest("Candidata supervisionata "+e.getCategoria(),e.getPivaFornitore(),e.getDirezione(),
            e.getTipoDocumento(),e.getNatura(),e.getAliquota(),keyword,e.getVeicoloId(),e.getTrattamento(),e.getClassificazione(),
            e.getDetraibilita(),100,null,null);
        return new PromozioneCandidata(request,versioneCorrente,group.size(),consistency);
    }

    private EsempioApprendimentoIva esempioMaggioritario(List<EsempioApprendimentoIva> group){
        Map<String,Long> counts=group.stream().collect(Collectors.groupingBy(this::outcomeKey,Collectors.counting()));
        String majority=counts.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
        return group.stream().filter(e->outcomeKey(e).equals(majority))
            .max(Comparator.comparing(EsempioApprendimentoIva::getConfermatoIl)).orElseThrow();
    }

    private boolean matchRule(RegolaClassificazioneIva r,DocumentoAmministrativo d,String direction,String type,String nature,BigDecimal rate,String piva,String description,Long vehicleId){
        if(r.getStato()!=RegolaClassificazioneIva.Stato.ATTIVA)return false;
        if(r.getValidaDal()!=null&&(d.getDataDocumento()==null||d.getDataDocumento().isBefore(r.getValidaDal())))return false;
        if(r.getValidaAl()!=null&&(d.getDataDocumento()==null||d.getDataDocumento().isAfter(r.getValidaAl())))return false;
        return blank(r.getDirezione(),direction)&&blank(r.getTipoDocumento(),type)&&blank(r.getNatura(),nature)
            &&(r.getAliquota()==null||(rate!=null&&rate.compareTo(r.getAliquota())==0))
            &&(r.getPivaFornitore()==null||r.getPivaFornitore().isBlank()||r.getPivaFornitore().replaceAll("\\s","").equals(piva))
            &&(r.getDescrizioneContiene()==null||r.getDescrizioneContiene().isBlank()||description.contains(normalizza(r.getDescrizioneContiene())))
            &&(r.getVeicoloId()==null||Objects.equals(r.getVeicoloId(),vehicleId));
    }
    private boolean blank(String expected,String actual){return expected==null||expected.isBlank()||expected.equalsIgnoreCase(Objects.toString(actual,""));}
    private boolean sameOutcome(EsempioApprendimentoIva e,String t,String c,BigDecimal d,String category){return e.getTrattamento().equals(t)&&e.getClassificazione().equals(c)&&canon(e.getDetraibilita()).equals(canon(d))&&Objects.equals(e.getCategoria(),category);}
    private String outcomeKey(EsempioApprendimentoIva e){return Objects.toString(e.getCategoria(),"")+"|"+e.getTrattamento()+"|"+e.getClassificazione()+"|"+canon(e.getDetraibilita());}
    private int similarita(EsempioApprendimentoIva e,String p,String t,String n,BigDecimal r,Set<String> k,Long v,String practiceHolder,Map<String,Integer> weights){
        int score=0;if(!p.isBlank()&&p.equals(e.getPivaFornitore()))score+=weights.get("pivaFornitore");
        if(!t.isBlank()&&t.equals(e.getTipoDocumento()))score+=weights.get("tipoDocumento");
        if(!n.isBlank()&&n.equals(e.getNatura()))score+=weights.get("natura");
        if(r!=null&&e.getAliquota()!=null&&r.compareTo(e.getAliquota())==0)score+=weights.get("aliquota");
        Set<String> ek=new HashSet<>(paroleChiave(e.getParoleChiave()));if(!k.isEmpty()&&!ek.isEmpty()){
            long overlap=k.stream().filter(ek::contains).count();score+=Math.min(weights.get("paroleChiave"),(int)(weights.get("paroleChiave")*overlap/Math.max(1,k.size())));}
        if(v!=null&&v.equals(e.getVeicoloId()))score+=weights.get("veicolo");
        if(practiceHolder!=null&&!practiceHolder.isBlank()&&practiceHolder.equalsIgnoreCase(e.getIntestatarioPratica()))score+=weights.get("intestatarioPratica");
        return score;
    }
    private Map<String,Integer> calcolaPesi(List<EsempioApprendimentoIva> examples,String p,String t,String n,BigDecimal r,Set<String> keywords,Long vehicleId,String practiceHolder){
        Map<String,Integer> weights=new LinkedHashMap<>();
        weights.put("pivaFornitore",pesoDinamico(examples.stream().filter(e->!p.isBlank()&&p.equals(e.getPivaFornitore())).toList(),30));
        weights.put("tipoDocumento",pesoDinamico(examples.stream().filter(e->!t.isBlank()&&t.equals(e.getTipoDocumento())).toList(),15));
        weights.put("natura",pesoDinamico(examples.stream().filter(e->!n.isBlank()&&n.equals(e.getNatura())).toList(),15));
        weights.put("aliquota",pesoDinamico(examples.stream().filter(e->r!=null&&e.getAliquota()!=null&&r.compareTo(e.getAliquota())==0).toList(),10));
        weights.put("paroleChiave",pesoDinamico(examples.stream().filter(e->!keywords.isEmpty()&&keywords.stream().anyMatch(k->paroleChiave(e.getParoleChiave()).contains(k))).toList(),15));
        weights.put("veicolo",pesoDinamico(examples.stream().filter(e->vehicleId!=null&&vehicleId.equals(e.getVeicoloId())).toList(),15));
        weights.put("intestatarioPratica",pesoDinamico(examples.stream().filter(e->practiceHolder!=null&&!practiceHolder.isBlank()&&practiceHolder.equalsIgnoreCase(e.getIntestatarioPratica())).toList(),5));
        return weights;
    }
    // I pesi non sono opachi: per ogni attributo il peso base viene ridotto in proporzione
    // all'incoerenza degli esiti storici che condividono quel valore. Ogni conferma/correzione
    // cambia il campione e quindi i pesi calcolati alla richiesta successiva.
    private int pesoDinamico(List<EsempioApprendimentoIva> subset,int base){
        if(subset.size()<2)return base;
        Map<String,Long> outcomes=subset.stream().collect(Collectors.groupingBy(e->e.getCategoria()+"|"+e.getTrattamento()+"|"+e.getClassificazione()+"|"+canon(e.getDetraibilita()),Collectors.counting()));
        long majority=outcomes.values().stream().mapToLong(Long::longValue).max().orElse(0);
        double consistency=(double)majority/subset.size();
        return Math.max(1,(int)Math.round(base*(0.5+0.5*consistency)));
    }
    private String patternKey(EsempioApprendimentoIva e){return patternKey(e.getPivaFornitore(),e.getDirezione(),e.getTipoDocumento(),e.getNatura(),e.getAliquota(),e.getDescrizioneNormalizzata(),e.getVeicoloId(),e.getIntestatarioPratica());}
    private String patternKey(String p,String d,String t,String n,BigDecimal r,String description){
        return patternKey(p,d,t,n,r,description,null,null);
    }
    private String patternKey(String p,String d,String t,String n,BigDecimal r,String description,Long vehicleId){
        return patternKey(p,d,t,n,r,description,vehicleId,null);
    }
    private String patternKey(String p,String d,String t,String n,BigDecimal r,String description,Long vehicleId,String practiceHolder){
        return sha256(String.join("|",Objects.toString(p,"").replaceAll("\\s",""),
            Objects.toString(d,"").toUpperCase(Locale.ROOT),Objects.toString(t,"").toUpperCase(Locale.ROOT),
            Objects.toString(n,"").toUpperCase(Locale.ROOT),canon(r),String.join(" ",paroleChiave(description)),Objects.toString(vehicleId,""),
            Objects.toString(practiceHolder,"").toUpperCase(Locale.ROOT)));
    }
    private String canon(BigDecimal value){return value==null?"":value.stripTrailingZeros().toPlainString();}

    private String descrizioni(JsonNode root,String nature,BigDecimal rate){
        JsonNode lines=root.path("campiDocumento").path("datiBeniServiziCompleti").path("DettaglioLinee");
        if(!lines.isArray())return root.path("descrizione").asText("");
        List<String> descriptions=new ArrayList<>();
        for(JsonNode line:lines){
            String ln=line.path("Natura").asText("");BigDecimal lr=decimal(line.path("AliquotaIVA"));
            if((nature==null||nature.isBlank()||nature.equalsIgnoreCase(ln))&&(rate==null||lr==null||rate.compareTo(lr)==0))
                descriptions.add(line.path("Descrizione").asText(""));
        }
        return String.join(" ",descriptions);
    }
    private String normalizza(String value){
        String n=Normalizer.normalize(Objects.toString(value,"").toLowerCase(Locale.ROOT),Normalizer.Form.NFD)
            .replaceAll("\\p{M}+","").replaceAll("[^a-z0-9 ]"," ").replaceAll("\\s+"," ").trim();
        return n.length()>4000?n.substring(0,4000):n;
    }
    private List<String> paroleChiave(String value){
        return Arrays.stream(Objects.toString(value,"").toLowerCase(Locale.ROOT).split("\\s+"))
            .filter(x->x.length()>=3&&!STOP.contains(x)).distinct().sorted().limit(40).toList();
    }
    private String pivaControparte(JsonNode root,String direction){
        String key="ACQUISTO".equals(direction)?"cedentePrestatore":"cessionarioCommittente";
        JsonNode p=root.path(key);if(p.isMissingNode())p=root.path("campiDocumento").path(key);
        return first(p.path("partitaIva").asText(""),p.path("DatiAnagrafici").path("IdFiscaleIVA").path("IdCodice").asText(""));
    }
    private BigDecimal decimal(JsonNode n){if(n==null||n.isMissingNode()||n.isNull()||n.asText().isBlank())return null;try{return new BigDecimal(n.asText().replace(',','.'));}catch(Exception e){return null;}}
    private Long longValue(String s){try{return s==null||s.isBlank()?null:Long.valueOf(s);}catch(Exception e){return null;}}
    private String first(String... values){for(String v:values)if(v!=null&&!v.isBlank())return v.trim();return null;}
    private boolean esplicitamenteTest(DocumentoAmministrativo d,JsonNode root){
        Set<String> excluded=Set.of("TEST","ANNULLATO","ANNULLATA","CANCELLATO","CANCELLATA");
        return Objects.toString(d.getNumeroDocumento(),"").toUpperCase(Locale.ROOT).startsWith("TEST-")
            || root.path("test").asBoolean(false)||root.path("isTest").asBoolean(false)
            || "TEST".equalsIgnoreCase(root.path("ambiente").asText(""))
            || root.path("annullato").asBoolean(false)
            || root.path("duplicato").asBoolean(false)||root.path("duplicatoRilevato").asBoolean(false)
            || root.path("duplicate").asBoolean(false)
            || excluded.contains(root.path("statoDocumento").asText("").toUpperCase(Locale.ROOT))
            || excluded.contains(root.path("stato").asText("").toUpperCase(Locale.ROOT));
    }
    private String categoriaEconomicaDocumento(DocumentoAmministrativo documento, JsonNode root) {
        JsonNode fields=root.path("campiDocumento");
        StringBuilder supplier=new StringBuilder();
        if(documento.getAnagrafica()!=null && documento.getAnagrafica().getDenominazione()!=null)
            supplier.append(documento.getAnagrafica().getDenominazione()).append(' ');
        appendText(supplier,fields.path("cedentePrestatore").path("denominazione"));
        appendText(supplier,fields.path("fornitore").path("denominazione"));
        appendText(supplier,fields.path("xmlCompleto").path("FatturaElettronicaHeader")
            .path("CedentePrestatore").path("DatiAnagrafici").path("Anagrafica").path("Denominazione"));
        if(documento.getDescrizione()!=null) supplier.append(' ').append(documento.getDescrizione());

        JsonNode lines=fields.path("datiBeniServiziCompleti").path("DettaglioLinee");
        if(lines.isMissingNode()||lines.isNull()){
            JsonNode body=fields.path("xmlCompleto").path("FatturaElettronicaBody");
            if(body.isArray()&&body.size()==1)body=body.get(0);
            lines=body.path("DatiBeniServizi").path("DettaglioLinee");
        }
        StringBuilder descriptions=new StringBuilder();
        Set<String> natures=new LinkedHashSet<>();
        if(lines.isArray()) for(JsonNode line:lines){
            appendText(descriptions,line.has("descrizione")?line.path("descrizione"):line.path("Descrizione"));
            String n=line.has("natura")?line.path("natura").asText(""):line.path("Natura").asText("");
            if(!n.isBlank())natures.add(n);
        } else if(lines.isObject()){
            appendText(descriptions,lines.has("descrizione")?lines.path("descrizione"):lines.path("Descrizione"));
            String n=lines.has("natura")?lines.path("natura").asText(""):lines.path("Natura").asText("");
            if(!n.isBlank())natures.add(n);
        }
        JsonNode summaries=root.path("riepiloghiIva");
        if(!summaries.isArray()||summaries.isEmpty())summaries=fields.path("riepiloghiIva");
        if(summaries.isArray())for(JsonNode summary:summaries){
            appendText(descriptions,summary.path("riferimentoNormativo"));
            String n=summary.path("natura").asText("");
            if(!n.isBlank())natures.add(n);
        }
        return ClassificazioneEconomicaPreview.classificaDocumento(supplier.toString(),descriptions.toString(),natures).categoria();
    }

    private void appendText(StringBuilder target,JsonNode value){
        if(value!=null&&!value.isMissingNode()&&!value.isNull()){
            String text=value.asText("");
            if(!text.isBlank())target.append(' ').append(text);
        }
    }

    private boolean autorizzatoApprendimento(String user){
        Set<String> allowed=Arrays.stream(Objects.toString(utentiAutorizzati,"").split(",")).map(String::trim).filter(x->!x.isBlank()).collect(Collectors.toSet());
        if(allowed.isEmpty()&&approvatoreUsername!=null&&!approvatoreUsername.isBlank())allowed=Set.of(approvatoreUsername.trim());
        return allowed.stream().anyMatch(x->x.equalsIgnoreCase(Objects.toString(user,"")));
    }
    private String actor(){var a=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();return a==null?"":a.getName();}
    private String sha256(String s){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Objects.toString(s,"").getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
}
