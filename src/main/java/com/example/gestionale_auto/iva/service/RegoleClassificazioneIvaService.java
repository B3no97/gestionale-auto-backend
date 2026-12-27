package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.iva.dto.RegolaClassificazioneIvaRequest;
import com.example.gestionale_auto.iva.model.RegolaClassificazioneIva;
import com.example.gestionale_auto.iva.repository.RegolaClassificazioneIvaRepository;
import com.example.gestionale_auto.repository.AutoRepository;
import org.springframework.beans.factory.annotation.Autowired;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.time.LocalDate;
import java.util.*;

@Service @RequiredArgsConstructor
public class RegoleClassificazioneIvaService {
    private final RegolaClassificazioneIvaRepository repository;
    private final DocumentoAmministrativoRepository documenti;
    private final ObjectMapper mapper;
    @Autowired(required=false) private AutoRepository autoRepository;
    @Value("${vecto.iva.regole.approvatore.username:}")
    private String approvatoreUsername;

    @Transactional(readOnly=true) public List<RegolaClassificazioneIva> elenco(){ return repository.findAllByOrderByCodiceRegolaAscVersioneDesc(); }

    @Transactional public RegolaClassificazioneIva crea(RegolaClassificazioneIvaRequest r){
        valida(r);
        String code=UUID.randomUUID().toString();
        return salvaNuovaVersione(code,1,r);
    }

    @Transactional public RegolaClassificazioneIva creaCandidataSupervisionata(RegolaClassificazioneIvaRequest r,
            String versioneCandidata,int esempi,java.math.BigDecimal coerenza){
        RegolaClassificazioneIva draft=crea(r);
        audit(draft,"CANDIDATO_SUPERVISIONATO_PROMOSSO_IN_BOZZA",Map.of(
            "versioneCandidata",Objects.toString(versioneCandidata,""),
            "esempi",esempi,"coerenza",Objects.toString(coerenza,""),
            "statoRegola","BOZZA","richiedeApprovazioneEsplicita",true));
        return repository.save(draft);
    }

    @Transactional public RegolaClassificazioneIva aggiorna(Long id, RegolaClassificazioneIvaRequest r){
        RegolaClassificazioneIva old=carica(id);
        if(old.getStato()!=RegolaClassificazioneIva.Stato.BOZZA) throw conflict("Solo una bozza può essere modificata; creare una nuova versione.");
        valida(r);
        return applica(old,r);
    }

    @Transactional public RegolaClassificazioneIva nuovaVersione(Long id, RegolaClassificazioneIvaRequest r){
        RegolaClassificazioneIva old=carica(id); valida(r);
        int next=repository.findByCodiceRegolaOrderByVersioneDesc(old.getCodiceRegola()).stream().mapToInt(x->x.getVersione()).max().orElse(0)+1;
        return salvaNuovaVersione(old.getCodiceRegola(),next,r);
    }

    @Transactional(readOnly=true) public Map<String,Object> anteprima(Long id){
        RegolaClassificazioneIva rule=carica(id);
        List<Map<String,Object>> matches=new ArrayList<>();
        int docs=0, lines=0;
        Pageable pageable=PageRequest.of(0,50);
        Page<DocumentoAmministrativo> page;
        do {
            page=documenti.findAllByDataDocumentoBetweenAndDatiEstrattiIsNotNullOrderByDataDocumentoAscIdAsc(
                rule.getValidaDal()==null?LocalDate.of(1900,1,1):rule.getValidaDal(),
                rule.getValidaAl()==null?LocalDate.of(2999,12,31):rule.getValidaAl(),pageable);
            for(DocumentoAmministrativo d:page.getContent()){
                if(d.getStato()==DocumentoAmministrativo.Stato.ARCHIVIATO) continue;
                try {
                    JsonNode root=mapper.readTree(d.getDatiEstratti());
                    JsonNode summaries=root.path("riepiloghiIva");
                    int matched=0, rowIndex=0;
                    for(JsonNode row:summaries){
                        if(match(rule,d,root,row,rowIndex)){ matched++; lines++; }
                        rowIndex++;
                    }
                    if(matched>0){ docs++; matches.add(Map.of("documentoId",d.getId(),"righeCoinvolte",matched,
                        "quadraturaOk",root.path("campiDocumento").path("quadraturaIva").path("coerente").asBoolean(false),
                        "parserVersione",root.path("campiDocumento").path("versioneParserIva").asInt(0),
                        "snapshotHash",hashSnapshot(d.getDatiEstratti()))); }
                } catch(Exception ignored) { }
            }
            if(page.hasNext()) pageable=page.nextPageable();
        } while(page.hasNext());
        Map<String,Object> result=new LinkedHashMap<>();
        result.put("regolaId",id); result.put("stato",rule.getStato()); result.put("documentiCoinvolti",docs);
        result.put("righeCoinvolte",lines); result.put("anteprima",matches);
        try {
            result.put("fingerprint", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(mapper.writeValueAsBytes(matches))));
        } catch (Exception ex) { throw new IllegalStateException("Impossibile calcolare fingerprint anteprima regola", ex); }
        result.put("nota","Anteprima non mutante. Le righe con quadratura non coerente o parser obsoleto restano eccezioni; attivazione separata e approvazione esplicita obbligatorie.");
        return result;
    }

    @Transactional public RegolaClassificazioneIva approva(Long id,String conferma){
        String actor=utente();
        if(approvatoreUsername==null||approvatoreUsername.isBlank())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Approvatore fiscale non configurato. Impostare VECTO_IVA_REGOLE_APPROVATORE_USERNAME con l'account Simone autorizzato.");
        if(!actor.equalsIgnoreCase(approvatoreUsername.trim()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Solo l'account approvatore configurato può approvare le regole IVA.");
        if(!"APPROVO COME SIMONE".equals(conferma)) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Conferma esplicita richiesta: digitare APPROVO COME SIMONE.");
        RegolaClassificazioneIva r=carica(id);
        if(r.getStato()!=RegolaClassificazioneIva.Stato.BOZZA) throw conflict("È approvabile soltanto una bozza.");
        Map<String,Object> impact=anteprima(id);
        r.setStato(RegolaClassificazioneIva.Stato.APPROVATA); r.setApprovataDa(actor); r.setApprovataIl(Instant.now());
        audit(r,"APPROVATA",Map.of("documentiAnteprima",impact.get("documentiCoinvolti"),"righeAnteprima",impact.get("righeCoinvolte")));
        return repository.save(r);
    }

    @Transactional public RegolaClassificazioneIva attiva(Long id,String fingerprintAnteprima){
        RegolaClassificazioneIva r=carica(id);
        if(r.getStato()!=RegolaClassificazioneIva.Stato.APPROVATA) throw conflict("Solo regole approvate possono essere attivate.");
        if(fingerprintAnteprima==null||fingerprintAnteprima.isBlank()) throw conflict("Prima dell’attivazione eseguire e confermare l’anteprima impatto.");
        String fingerprintCorrente=Objects.toString(anteprima(id).get("fingerprint"),"");
        if(!fingerprintCorrente.equals(fingerprintAnteprima)) throw conflict("L’impatto è cambiato dall’anteprima: ricaricare l’impatto prima di attivare.");
        List<RegolaClassificazioneIva> active=repository.findAllByStatoOrderByPrioritaAsc(RegolaClassificazioneIva.Stato.ATTIVA);
        for(RegolaClassificazioneIva x:active) if(x.getPriorita().equals(r.getPriorita()) && overlap(x,r) && criteriaOverlap(x,r))
            throw conflict("Conflitto: esiste una regola attiva con stessa priorità e criteri sovrapposti (id "+x.getId()+").");
        r.setStato(RegolaClassificazioneIva.Stato.ATTIVA); audit(r,"ATTIVATA",Map.of("approvataDa",Objects.toString(r.getApprovataDa(),"")));
        return repository.save(r);
    }

    @Transactional public RegolaClassificazioneIva disattiva(Long id){
        RegolaClassificazioneIva r=carica(id);
        if(r.getStato()!=RegolaClassificazioneIva.Stato.ATTIVA) throw conflict("La regola non è attiva.");
        r.setStato(RegolaClassificazioneIva.Stato.DISATTIVATA); audit(r,"DISATTIVATA",Map.of()); return repository.save(r);
    }

    private String hashSnapshot(String snapshot){
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest(Objects.toString(snapshot,"").getBytes(java.nio.charset.StandardCharsets.UTF_8))); }
        catch(Exception ex){ throw new IllegalStateException("Impossibile calcolare hash snapshot documento",ex); }
    }

    private boolean match(RegolaClassificazioneIva r,DocumentoAmministrativo d,JsonNode root,JsonNode row,int rowIndex){
        LocalDate date=d.getDataDocumento();
        if(r.getValidaDal()!=null && (date==null||date.isBefore(r.getValidaDal()))) return false;
        if(r.getValidaAl()!=null && (date==null||date.isAfter(r.getValidaAl()))) return false;
        String direction=root.path("campiDocumento").path("direzioneSuggerita").asText("");
        if(direction.isBlank()) direction=switch(d.getTipo()){case FATTURA_ACQUISTO -> "ACQUISTO"; case FATTURA_VENDITA -> "VENDITA"; default -> "DA_VERIFICARE";};
        if(r.getDirezione()!=null&&!r.getDirezione().isBlank()&&!r.getDirezione().equalsIgnoreCase(direction)) return false;
        if(r.getTipoDocumento()!=null&&!r.getTipoDocumento().isBlank()&&!r.getTipoDocumento().equalsIgnoreCase(root.path("campiDocumento").path("tipoDocumento").asText(""))) return false;
        if(r.getNatura()!=null&&!r.getNatura().isBlank()&&!r.getNatura().equalsIgnoreCase(row.path("natura").asText(""))) return false;
        if(r.getAliquota()!=null) {
            try { if(row.path("aliquotaIva").isMissingNode() || new java.math.BigDecimal(row.path("aliquotaIva").asText("0")).compareTo(r.getAliquota())!=0) return false; }
            catch(NumberFormatException ex) { return false; }
        }
        if(r.getDescrizioneContiene()!=null&&!r.getDescrizioneContiene().isBlank()){
            JsonNode lines=root.path("campiDocumento").path("datiBeniServiziCompleti").path("DettaglioLinee");
            if(!lines.isArray()||rowIndex<0||rowIndex>=lines.size()) return false;
            String description=lines.get(rowIndex).path("Descrizione").asText("").toLowerCase(Locale.ROOT);
            if(!description.contains(r.getDescrizioneContiene().toLowerCase(Locale.ROOT))) return false;
        }
        if(r.getVeicoloId()!=null && !r.getVeicoloId().toString().equals(root.path("prevalidazioneMargineN5").path("veicoloId").asText(""))) return false;
        if(r.getPivaFornitore()!=null&&!r.getPivaFornitore().isBlank()){
            String partyVat=partitaIvaControparte(root,direction);
            if(!r.getPivaFornitore().replaceAll("\\s","").equals(partyVat)) return false;
        }
        return true;
    }
    private String partitaIvaControparte(JsonNode root,String direction){
        String key="ACQUISTO".equalsIgnoreCase(direction)?"cedentePrestatore":"VENDITA".equalsIgnoreCase(direction)?"cessionarioCommittente":"";
        if(key.isBlank()) return "";
        JsonNode fields=root.path(key);
        if(fields.isMissingNode()) fields=root.path("campiDocumento").path(key);
        String vat=fields.path("partitaIva").asText("");
        if(vat.isBlank()) vat=fields.path("DatiAnagrafici").path("IdFiscaleIVA").path("IdCodice").asText("");
        return vat.replaceAll("\\s","").trim();
    }

    private boolean overlap(RegolaClassificazioneIva a,RegolaClassificazioneIva b){
        LocalDate a1=a.getValidaDal()==null?LocalDate.MIN:a.getValidaDal(), a2=a.getValidaAl()==null?LocalDate.MAX:a.getValidaAl();
        LocalDate b1=b.getValidaDal()==null?LocalDate.MIN:b.getValidaDal(), b2=b.getValidaAl()==null?LocalDate.MAX:b.getValidaAl();
        return !a1.isAfter(b2)&&!b1.isAfter(a2);
    }
    private boolean criteriaOverlap(RegolaClassificazioneIva a,RegolaClassificazioneIva b){
        return eqOrBlank(a.getPivaFornitore(),b.getPivaFornitore())&&eqOrBlank(a.getDirezione(),b.getDirezione())
            &&eqOrBlank(a.getTipoDocumento(),b.getTipoDocumento())&&eqOrBlank(a.getNatura(),b.getNatura())
            &&(a.getAliquota()==null||b.getAliquota()==null||a.getAliquota().compareTo(b.getAliquota())==0)
            &&(a.getVeicoloId()==null||b.getVeicoloId()==null||a.getVeicoloId().equals(b.getVeicoloId()));
    }
    private boolean eqOrBlank(String a,String b){return a==null||a.isBlank()||b==null||b.isBlank()||a.equalsIgnoreCase(b);}
    private RegolaClassificazioneIva salvaNuovaVersione(String code,int version,RegolaClassificazioneIvaRequest r){
        RegolaClassificazioneIva x=new RegolaClassificazioneIva(); x.setCodiceRegola(code); x.setVersione(version); x.setCreataDa(utente()); x.setStato(RegolaClassificazioneIva.Stato.BOZZA); return applica(x,r);
    }
    private RegolaClassificazioneIva applica(RegolaClassificazioneIva x,RegolaClassificazioneIvaRequest r){
        x.setNome(r.nome()); x.setPivaFornitore(r.pivaFornitore()); x.setDirezione(r.direzione()); x.setTipoDocumento(r.tipoDocumento());
        x.setNatura(r.natura()); x.setAliquota(r.aliquota()); x.setDescrizioneContiene(r.descrizioneContiene()); x.setVeicoloId(r.veicoloId());
        x.setTrattamento(r.trattamento()); x.setClassificazione(r.classificazione()); x.setPercentualeDetraibilita(r.percentualeDetraibilita());
        x.setPriorita(r.priorita()); x.setValidaDal(r.validaDal()); x.setValidaAl(r.validaAl());
        if(r.validaDal()!=null&&r.validaAl()!=null&&r.validaDal().isAfter(r.validaAl())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Validità non valida.");
        audit(x,"SALVATA_BOZZA",Map.of("versione",x.getVersione())); return repository.save(x);
    }
    private void valida(RegolaClassificazioneIvaRequest r){
        if(r==null||r.priorita()==null||r.priorita()<1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Priorità obbligatoria e positiva.");
        boolean marginVehicleRule=r.trattamento()!=null && "REGIME_MARGINE".equals(r.trattamento())
            && r.natura()!=null && r.natura().toUpperCase(Locale.ROOT).startsWith("N5")
            && r.veicoloId()!=null && r.percentualeDetraibilita()!=null
            && r.percentualeDetraibilita().compareTo(java.math.BigDecimal.ZERO)==0
            && Set.of("ACQUISTO_VEICOLO_MARGINE","VENDITA_VEICOLO_MARGINE").contains(r.classificazione())
            && (("ACQUISTO".equals(r.direzione()) && "ACQUISTO_VEICOLO_MARGINE".equals(r.classificazione()))
                || ("VENDITA".equals(r.direzione()) && "VENDITA_VEICOLO_MARGINE".equals(r.classificazione())));
        if(!marginVehicleRule && !Set.of("ORDINARIO","ESENTE","NON_IMPONIBILE","FUORI_CAMPO","REVERSE_CHARGE","ALTRO").contains(r.trattamento()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Trattamento non ammesso: REGIME_MARGINE è consentito soltanto con Natura N5, veicolo, direzione e detraibilità 0% espliciti.");
        if(marginVehicleRule && (autoRepository==null || !autoRepository.existsById(r.veicoloId())))
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"La regola N5 deve riferirsi a un veicolo realmente presente nel parco auto.");
        if(!marginVehicleRule && !coerenteEsito(r.trattamento(),r.classificazione()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Trattamento e classificazione fiscale non coerenti.");
        if(r.natura()!=null&&r.natura().toUpperCase(Locale.ROOT).startsWith("N5")&&!marginVehicleRule)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"N5 richiede una regola veicolo specifica, con prova documentale e detraibilità 0%.");
        if(r.percentualeDetraibilita()!=null&&(r.percentualeDetraibilita().signum()<0||r.percentualeDetraibilita().compareTo(new java.math.BigDecimal("100"))>0))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Detraibilità fuori intervallo.");
    }
    private boolean coerenteEsito(String treatment,String classification){
        if("ESENTE".equals(treatment)) return "ESENTE".equals(classification);
        if("NON_IMPONIBILE".equals(treatment)) return "NON_IMPONIBILE".equals(classification);
        if("FUORI_CAMPO".equals(treatment)) return "FUORI_CAMPO".equals(classification);
        if("REVERSE_CHARGE".equals(treatment)) return "REVERSE_CHARGE".equals(classification);
        if("ALTRO".equals(treatment)) return "ALTRO".equals(classification);
        return "ORDINARIO".equals(treatment) && Set.of("VENDITA_ORDINARIA","SPESA_DETRAIBILE","SPESA_INDETRAIBILE","SPESA_PARZIALE").contains(classification);
    }

    private void audit(RegolaClassificazioneIva r,String action,Map<String,Object> data){
        try{List<Map<String,Object>> events=new ArrayList<>(); if(r.getAuditJson()!=null) events.addAll(mapper.readValue(r.getAuditJson(),mapper.getTypeFactory().constructCollectionType(List.class,Map.class)));
            Map<String,Object> event=new LinkedHashMap<>(); event.put("azione",action); event.put("utente",utente()); event.put("data",Instant.now().toString()); event.putAll(data); events.add(event); r.setAuditJson(mapper.writeValueAsString(events));
        }catch(Exception e){throw new IllegalStateException("Audit regola non serializzabile",e);}
    }
    private RegolaClassificazioneIva carica(Long id){return repository.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Regola IVA non trovata."));}
    private String utente(){var a=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();return a==null?"utente-non-identificato":a.getName();}
    private ResponseStatusException conflict(String m){return new ResponseStatusException(HttpStatus.CONFLICT,m);}
}
