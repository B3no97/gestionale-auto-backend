package com.example.gestionale_auto.iva.service;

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
                m.put("snapshotDisponibile", d.getDatiEstratti()!=null && !d.getDatiEstratti().isBlank());
                m.put("selezionabile", true);
                return m;
            }).toList();
        return Map.of("dal",dal,"al",al,"documenti",rows,"totale",rows.size(),
            "solaLettura",true,"percorso","CAMPIONE_T3","nessunaValidazioneReale",true);
    }

    @Transactional(readOnly = true)
    public Map<String,Object> dettaglio(Long id) {
        DocumentoAmministrativo d = documento(id);
        JsonNode root = snapshot(d);
        List<JsonNode> righe = new ArrayList<>();
        raccogliDettaglioLinee(root, righe);
        String targa = primo(root,"targa","Targa","numeroTarga","vehiclePlate");
        String vin = primo(root,"vin","VIN","numeroTelaio","NumeroTelaio");
        List<Auto> candidati = candidati(targa,vin);
        Map<String,Object> risultato = new LinkedHashMap<>();
        risultato.put("documentoId",d.getId()); risultato.put("tipo",d.getTipo());
        risultato.put("numeroDocumento",d.getNumeroDocumento()); risultato.put("dataDocumento",d.getDataDocumento());
        risultato.put("intestatario",d.getAnagrafica()==null?null:d.getAnagrafica().getDenominazione());
        risultato.put("descrizioneDocumento",d.getDescrizione());
        risultato.put("righeXml",righe); risultato.put("riepiloghiIva",primaArray(root,"riepiloghiIva","DatiRiepilogo"));
        risultato.put("suggerimentoVeicolo",Map.of("targaRilevata",Objects.toString(targa,""),
            "vinRilevato",Objects.toString(vin,""),"candidati",candidati.stream().map(this::autoView).toList(),
            "richiedeConfermaManuale",true));
        risultato.put("ruoloPraticaSuggerito",ruolo(d,root));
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
        if (selected!=null && !candidati(primo(root,"targa","Targa","numeroTarga","vehiclePlate"),
                primo(root,"vin","VIN","numeroTelaio","NumeroTelaio")).stream().anyMatch(a->a.getId().equals(selected.getId()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Veicolo non coerente con targa/VIN estratti; serve revisione manuale.");
        }
        BigDecimal costoFattura = valore(root,"totaleDocumento","totale","importoTotale");
        if (costoFattura==null) costoFattura=d.getTotale()==null?BigDecimal.ZERO:d.getTotale();
        BigDecimal costoMovimenti = selected==null?null:movimenti.findByVeicoloIdAndTipo(selected.getId(), Movimento.TipoMovimento.Costo)
            .stream().map(Movimento::getImporto).filter(Objects::nonNull).reduce(BigDecimal.ZERO,BigDecimal::add);
        BigDecimal scarto = costoMovimenti==null?null:costoFattura.subtract(costoMovimenti).setScale(2,RoundingMode.HALF_UP);
        boolean n5=contieneN5(root);
        return Map.ofEntries(
            Map.entry("documentoId",documentoId),Map.entry("veicoloConfermato",selected==null?Map.of():autoView(selected)),
            Map.entry("ruoloPratica",Objects.toString(ruoloPratica,"DA_CONFERMARE")),
            Map.entry("attestazioneN5",Map.of("presente",n5,"provenienzaVerificata",provenienzaVerificata,
                "mancataDetrazioneDocumentata",mancataDetrazioneDocumentata,
                "completa",!n5||(provenienzaVerificata&&mancataDetrazioneDocumentata))),
            Map.entry("riconciliazione",Map.of("costoFattura",costoFattura,"costoMovimenti",Objects.toString(costoMovimenti,"NON_DISPONIBILE"),
                "scarto",Objects.toString(scarto,"NON_CALCOLABILE"),"stato",scarto==null?"DA_RICONCILIARE":scarto.abs().compareTo(new BigDecimal("0.02"))<=0?"COERENTE":"SCARTO")),
            Map.entry("effettoCampione",Map.of("margine","SIMULAZIONE_NON_CONTABILE",
                "creditoOrdinario","NON_CALCOLATO_SENZA_CLASSIFICAZIONE_CONFERMATA",
                "creditoSospeso","IMPORTO_NON_VALIDATO")),
            Map.entry("confermabileComeApprendimento",true),Map.entry("applicato",false),
            Map.entry("nessunaValidazioneFiscale",true),Map.entry("nessunaLiquidazione",true));
    }


    @Transactional(readOnly = true)
    public Map<String,Object> anteprimaAggregata(List<Long> ids) {
        if(ids==null||ids.isEmpty()||ids.size()>100||new HashSet<>(ids).size()!=ids.size())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Selezionare da 1 a 100 documenti distinti.");
        BigDecimal acquisti=BigDecimal.ZERO, vendite=BigDecimal.ZERO, ivaOrdinaria=BigDecimal.ZERO, ivaSospesa=BigDecimal.ZERO;
        int n5=0, daVerificare=0;
        for(Long id:ids){
            DocumentoAmministrativo d=documento(id); JsonNode root=snapshot(d);
            BigDecimal totale=d.getTotale()==null?BigDecimal.ZERO:d.getTotale();
            BigDecimal imposta=d.getImposta()==null?BigDecimal.ZERO:d.getImposta();
            if(contieneN5(root)){n5++;ivaSospesa=ivaSospesa.add(imposta);} else ivaOrdinaria=ivaOrdinaria.add(imposta);
            if(d.getTipo()==DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO||d.getTipo()==DocumentoAmministrativo.Tipo.ATTO_ACQUISTO) acquisti=acquisti.add(totale);
            else if(d.getTipo()==DocumentoAmministrativo.Tipo.FATTURA_VENDITA||d.getTipo()==DocumentoAmministrativo.Tipo.ATTO_VENDITA) vendite=vendite.add(totale);
            else daVerificare++;
        }
        return Map.ofEntries(Map.entry("documenti",ids.size()),Map.entry("acquisti",acquisti),
            Map.entry("vendite",vendite),Map.entry("margineLordoSimulato",vendite.subtract(acquisti)),
            Map.entry("creditoOrdinarioStimato",ivaOrdinaria),Map.entry("creditoSospesoStimato",ivaSospesa),
            Map.entry("documentiN5",n5),Map.entry("documentiDaVerificare",daVerificare),
            Map.entry("natura","STIMA_NON_FISCALE"),Map.entry("applicato",false),
            Map.entry("nessunaRegistrazione",true),Map.entry("nessunaLiquidazione",true));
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
        if(node.isObject()){
            Iterator<Map.Entry<String,JsonNode>> it=node.fields();
            while(it.hasNext()){Map.Entry<String,JsonNode> e=it.next();
                if(e.getKey().equalsIgnoreCase("DettaglioLinee")||e.getKey().equalsIgnoreCase("dettaglioLinee")){
                    if(e.getValue().isArray())e.getValue().forEach(out::add);
                    else if(e.getValue().isObject())out.add(e.getValue());
                } else raccogliDettaglioLinee(e.getValue(),out);
            }
        } else if(node.isArray())node.forEach(n->raccogliDettaglioLinee(n,out));
    }
    private JsonNode primaArray(JsonNode root,String... keys){for(String k:keys){JsonNode n=root.path(k);if(n.isArray())return n;}return mapper.createArrayNode();}
    private String primo(JsonNode root,String... keys){for(String k:keys){JsonNode n=root.findValue(k);if(n!=null&&!n.isNull()&&!n.asText().isBlank())return n.asText().trim();}return null;}
    private List<Auto> candidati(String targa,String vin){
        Map<Long,Auto> found=new LinkedHashMap<>();
        if(targa!=null)auto.findByTargaIgnoreCase(targa).ifPresent(a->found.put(a.getId(),a));
        if(vin!=null)auto.findByNumeroTelaioIgnoreCase(vin).ifPresent(a->found.put(a.getId(),a));
        return new ArrayList<>(found.values());
    }
    private Map<String,Object> autoView(Auto a){return Map.of("id",a.getId(),"targa",a.getTarga(),"vin",Objects.toString(a.getNumeroTelaio(),""),"marca",a.getMarca(),"modello",a.getModello());}
    private String ruolo(DocumentoAmministrativo d,JsonNode root){
        String text=(Objects.toString(d.getDescrizione(),"")+" "+Objects.toString(primo(root,"descrizione","causale","tipoDocumento"),"")).toUpperCase(Locale.ROOT);
        if(d.getTipo()==DocumentoAmministrativo.Tipo.ATTO_ACQUISTO||text.contains("ACQUISTO"))return "ACQUISTO";
        if(d.getTipo()==DocumentoAmministrativo.Tipo.ATTO_VENDITA||text.contains("VENDITA")||text.contains("CESSIONE"))return "VENDITA";
        return "DA_CONFERMARE";
    }
    private boolean contieneN5(JsonNode root){return root.toString().toUpperCase(Locale.ROOT).contains("\"N5\"")||root.toString().toUpperCase(Locale.ROOT).contains("NATURA N5");}
    private BigDecimal valore(JsonNode root,String... keys){String v=primo(root,keys);try{return v==null?null:new BigDecimal(v.replace(',','.'));}catch(Exception e){return null;}}
}
