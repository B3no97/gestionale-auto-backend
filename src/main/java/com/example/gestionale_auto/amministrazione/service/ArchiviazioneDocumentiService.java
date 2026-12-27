package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.ArchiviazioneDocumentiRequest;
import com.example.gestionale_auto.amministrazione.dto.RipristinoDocumentoRequest;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.repository.*;
import com.example.gestionale_auto.contabilita.model.StatoPrimaNota;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.iva.model.StatoOperazioneMargineIva;
import com.example.gestionale_auto.iva.model.StatoRegistrazioneIva;
import com.example.gestionale_auto.iva.repository.OperazioneMargineIvaRepository;
import com.example.gestionale_auto.iva.repository.RegistrazioneIvaRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class ArchiviazioneDocumentiService {
 private final DocumentoAmministrativoRepository documenti;
 private final ImportazioneDocumentaleRepository importazioni;
 private final RegistrazioneIvaRepository registrazioni;
 private final OperazioneMargineIvaRepository margine;
 private final PrimaNotaRepository primeNote;
 private final AllegatoAmministrativoRepository allegati;
 private final ObjectMapper mapper;
 private final PlatformTransactionManager transactionManager;

 public Map<String,Object> anteprima(List<Long> ids) {
  List<Long> ordinati=normalizza(ids);
  List<Map<String,Object>> righe=new ArrayList<>();
  BigDecimal totale=BigDecimal.ZERO;
  int bloccati=0, archiviati=0, collegati=0;
  List<String> versioni=new ArrayList<>();
  for(Long id:ordinati) {
   DocumentoAmministrativo d=documenti.findById(id).orElse(null);
   if(d==null) { righe.add(Map.of("documentoId",id,"esito","NON_TROVATO","blocchi",List.of("Documento non trovato"))); bloccati++; continue; }
   List<String> blocchi=blocchi(d, false);
   boolean archived=d.getStato()==DocumentoAmministrativo.Stato.ARCHIVIATO;
   if(archived) archiviati++;
   if(!blocchi.isEmpty()||archived) bloccati++;
   int allegatiCount=allegati.findAllByDocumentoIdOrderByCaricatoIlDesc(id).size();
   List<ImportazioneDocumentale> queue=importazioni.findAllByDocumentoId(id);
   boolean importato=queue.stream().anyMatch(q->q.getStato()==ImportazioneDocumentale.Stato.REGISTRATA);
   versioni.add(id+":coda:"+queue.stream().map(q->q.getId()+"-"+q.getStato()+"-"+q.getSha256()).sorted().reduce("",(a,b)->a+";"+b));
   if(!queue.isEmpty()) collegati++;
   if(d.getTotale()!=null) totale=totale.add(d.getTotale());
   versioni.add(id+":"+d.getModificatoIl()+":"+d.getStato());
   Map<String,Object> row=new LinkedHashMap<>();
   row.put("documentoId",id); row.put("numeroDocumento",d.getNumeroDocumento());
   row.put("tipo",d.getTipo().name()); row.put("stato",d.getStato().name());
   row.put("dataDocumento",d.getDataDocumento()); row.put("controparte",d.getAnagrafica()==null?null:d.getAnagrafica().getDenominazione());
   row.put("totale",d.getTotale()); row.put("valuta",d.getValuta());
   row.put("origineImportazione",importato?"IMPORTAZIONE_COLLEGATA":"NON_DETERMINATA");
   row.put("importazioniCollegate",queue.size()); row.put("allegatiConservati",allegatiCount);
   row.put("importazioni",queue.stream().map(q->Map.of("id",q.getId(),"stato",q.getStato().name(),"sha256",q.getSha256()==null?"":q.getSha256(),"nomeOriginale",q.getNomeOriginale()==null?"":q.getNomeOriginale())).toList());
   row.put("blocchi",blocchi); row.put("esito",archived?"GIA_ARCHIVIATO":blocchi.isEmpty()?"ARCHIVIABILE":"BLOCCATO");
   righe.add(row);
  }
  Map<String,Object> result=new LinkedHashMap<>();
  result.put("tokenAnteprima",sha256(String.join("|",versioni)));
  result.put("documentiRichiesti",ordinati.size()); result.put("documentiTrovati",righe.stream().filter(r->!"NON_TROVATO".equals(r.get("esito"))).count());
  result.put("archiviabili",righe.stream().filter(r->"ARCHIVIABILE".equals(r.get("esito"))).count());
  result.put("bloccati",bloccati); result.put("giaArchiviati",archiviati);
  result.put("conCodaImportazione",collegati); result.put("totaleAggregato",totale);
  result.put("valuta","EUR"); result.put("elementi",righe);
  result.put("avvertenza","L'anteprima non cancella file né scritture. Le scadenze documentali non equivalgono a partite o residui finanziari.");
  return result;
 }

 public Map<String,Object> archivia(ArchiviazioneDocumentiRequest request) {
  List<Long> ids=normalizza(request.documentoIds());
  Map<String,Object> attuale=anteprima(ids);
  if(!Objects.equals(attuale.get("tokenAnteprima"),request.tokenAnteprima())) {
   List<Map<String,Object>> retry = verificaRetry(ids, request.tokenAnteprima());
   if(retry.size()==ids.size()) {
    String batch = String.valueOf(retry.get(0).get("batchId"));
    return Map.of("batchId",batch,"richiesti",ids.size(),"archiviati",ids.size(),"bloccati",0,"esiti",retry,"retryIdempotente",true);
   }
   throw new ResponseStatusException(HttpStatus.CONFLICT,"Anteprima non più valida: documenti o stati modificati. Ricaricare l'anteprima.");
  }
  String batchId=UUID.randomUUID().toString();
  List<Map<String,Object>> esiti=new ArrayList<>();
  for(Long id:ids) {
   Map<String,Object> esito=new TransactionTemplate(transactionManager).execute(status->archiviaSingolo(id,batchId,request.tokenAnteprima(),request.motivo()));
   esiti.add(esito==null?Map.of("documentoId",id,"esito","ERRORE"):esito);
  }
  return Map.of("batchId",batchId,"richiesti",ids.size(),"archiviati",esiti.stream().filter(e->"ARCHIVIATO".equals(e.get("esito"))).count(),
      "bloccati",esiti.stream().filter(e->"BLOCCATO".equals(e.get("esito"))).count(),"esiti",esiti);
 }

 private Map<String,Object> archiviaSingolo(Long id,String batchId,String token,String motivo) {
  DocumentoAmministrativo d=documenti.findByIdForUpdate(id).orElse(null);
  if(d==null) return Map.of("documentoId",id,"esito","NON_TROVATO");
  if(d.getStato()==DocumentoAmministrativo.Stato.ARCHIVIATO) return Map.of("documentoId",id,"esito","GIA_ARCHIVIATO");
  List<String> blocchi=blocchi(d, false);
  if(!blocchi.isEmpty()) return Map.of("documentoId",id,"esito","BLOCCATO","blocchi",blocchi);
  try {
   JsonNode parsed=d.getDatiEstratti()==null||d.getDatiEstratti().isBlank()?mapper.createObjectNode():mapper.readTree(d.getDatiEstratti());
   ObjectNode snapshot=parsed instanceof ObjectNode o?o:mapper.createObjectNode();
   ArrayNode audit=snapshot.withArray("auditArchiviazione");
   ObjectNode evento=mapper.createObjectNode();
   evento.put("azione","ARCHIVIAZIONE_LOGICA"); evento.put("batchId",batchId); evento.put("tokenAnteprima",token); evento.put("utente",utente());
   evento.put("data",Instant.now().toString()); evento.put("motivo",motivo.trim());
   evento.put("statoPrecedente",d.getStato().name()); evento.put("tipo",d.getTipo().name());
   evento.put("numeroDocumento",d.getNumeroDocumento()==null?"":d.getNumeroDocumento());
   evento.put("dataDocumento",d.getDataDocumento().toString());
   evento.put("totale",d.getTotale()==null?"":d.getTotale().toPlainString());
   audit.add(evento); d.setDatiEstratti(mapper.writeValueAsString(snapshot));
   d.setStato(DocumentoAmministrativo.Stato.ARCHIVIATO); documenti.saveAndFlush(d);
   List<ImportazioneDocumentale> queue=importazioni.findAllByDocumentoId(id);
   for(ImportazioneDocumentale item:queue) { item.setStato(ImportazioneDocumentale.Stato.ARCHIVIATA); importazioni.save(item); }
   return Map.of("documentoId",id,"esito","ARCHIVIATO","batchId",batchId,"codaArchiviata",queue.size(),"allegatiConservati",allegati.findAllByDocumentoIdOrderByCaricatoIlDesc(id).size());
  } catch(Exception e) {
   throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Snapshot non leggibile: archiviazione annullata per il documento "+id,e);
  }
 }

 public Map<String,Object> ripristina(Long id,RipristinoDocumentoRequest request) {
  return new TransactionTemplate(transactionManager).execute(status->{
   DocumentoAmministrativo d=documenti.findByIdForUpdate(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Documento non trovato."));
   if(d.getStato()!=DocumentoAmministrativo.Stato.ARCHIVIATO) throw new ResponseStatusException(HttpStatus.CONFLICT,"Il documento non è archiviato.");
   List<String> blocchi=blocchi(d, true);
   if(!blocchi.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Ripristino bloccato: "+String.join("; ",blocchi));
   try {
    JsonNode root=mapper.readTree(d.getDatiEstratti()); ArrayNode audit=(ArrayNode)root.path("auditArchiviazione");
    if(audit.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Audit di archiviazione assente.");
    JsonNode ultimo=audit.get(audit.size()-1);
    if(!"ARCHIVIAZIONE_LOGICA".equals(ultimo.path("azione").asText())) throw new ResponseStatusException(HttpStatus.CONFLICT,"Ultimo evento non ripristinabile.");
    if(d.getModificatoIl()!=null && request.versioneAttesa()!=d.getModificatoIl().toEpochMilli()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Versione documento cambiata.");
    String stato=ultimo.path("statoPrecedente").asText("REGISTRATO");
    d.setStato(DocumentoAmministrativo.Stato.valueOf(stato));
    ObjectNode evento=mapper.createObjectNode(); evento.put("azione","RIPRISTINO"); evento.put("utente",utente()); evento.put("data",Instant.now().toString()); evento.put("motivo",request.motivo());
    audit.add(evento); d.setDatiEstratti(mapper.writeValueAsString(root)); documenti.save(d);
    for(ImportazioneDocumentale item:importazioni.findAllByDocumentoId(id)) if(item.getStato()==ImportazioneDocumentale.Stato.ARCHIVIATA) { item.setStato(ImportazioneDocumentale.Stato.REGISTRATA); importazioni.save(item); }
    return Map.of("documentoId",id,"stato","RIPRISTINATO");
   } catch(ResponseStatusException e){ throw e; } catch(Exception e){ throw new ResponseStatusException(HttpStatus.CONFLICT,"Audit non ripristinabile.",e); }
  });
 }


 private List<Map<String,Object>> verificaRetry(List<Long> ids,String token) {
  List<Map<String,Object>> result=new ArrayList<>();
  for(Long id:ids) {
   DocumentoAmministrativo d=documenti.findById(id).orElse(null);
   if(d==null||d.getStato()!=DocumentoAmministrativo.Stato.ARCHIVIATO||d.getDatiEstratti()==null) return List.of();
   try {
    JsonNode root=mapper.readTree(d.getDatiEstratti()); JsonNode audit=root.path("auditArchiviazione");
    JsonNode match=null;
    for(JsonNode event:audit) if("ARCHIVIAZIONE_LOGICA".equals(event.path("azione").asText())&&token.equals(event.path("tokenAnteprima").asText())) match=event;
    if(match==null) return List.of();
    result.add(Map.of("documentoId",id,"esito","ARCHIVIATO","batchId",match.path("batchId").asText(),"retryIdempotente",true));
   } catch(Exception e){ return List.of(); }
  }
  return result;
 }

 private List<String> blocchi(DocumentoAmministrativo d, boolean ripristino) {
  Long id=d.getId(); List<String> b=new ArrayList<>();
  List<ImportazioneDocumentale> queue=importazioni.findAllByDocumentoId(id);
  boolean importazioneValida=queue.stream().anyMatch(q->ripristino ? q.getStato()==ImportazioneDocumentale.Stato.ARCHIVIATA : q.getStato()==ImportazioneDocumentale.Stato.REGISTRATA);
  if(!importazioneValida) b.add("Documento non collegato a una coda di importazione valida: i documenti preesistenti non sono archiviabili da questa funzione.");
  if(registrazioni.existsByDocumentoIdAndStatoNot(id,StatoRegistrazioneIva.STORNATA)) b.add("Registrazione IVA non stornata: annullare/stornare con procedura fiscale dedicata.");
  if(margine.existsByDocumentoIdAndStatoNot(id,StatoOperazioneMargineIva.STORNATA)) b.add("Operazione margine attiva: stornare con procedura dedicata.");
  if(primeNote.existsByDocumentoId(id)) b.add("Prima nota collegata (anche bozza, contabilizzata, annullata o storno): gestire la scrittura con procedura contabile.");
  try {
   JsonNode snapshot=d.getDatiEstratti()==null||d.getDatiEstratti().isBlank()?mapper.createObjectNode():mapper.readTree(d.getDatiEstratti());
   if("CONFERMATA_STAGING".equals(snapshot.path("revisioneIva").path("stato").asText()))
    b.add("Revisione IVA confermata nello snapshot: riaprire o stornare con la procedura fiscale dedicata.");
   String statoAutomazione=snapshot.path("automazioneContabile").path("stato").asText("");
   if(!statoAutomazione.isBlank() && !"IN_ATTESA".equals(statoAutomazione))
    b.add("Automazione contabile presente ("+statoAutomazione+"): completare/verificare la relativa procedura prima dell'archiviazione.");
  } catch(Exception e) {
   b.add("Snapshot documentale non leggibile: impossibile verificare revisione IVA e automazione.");
  }
  return b;
 }
 private List<Long> normalizza(List<Long> ids) {
  if(ids==null||ids.isEmpty()||ids.size()>100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Selezionare da 1 a 100 documenti.");
  List<Long> unique=ids.stream().filter(Objects::nonNull).distinct().sorted().toList();
  if(unique.size()!=ids.size()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"La selezione contiene ID nulli o duplicati.");
  return unique;
 }
 private String utente(){ Authentication a=SecurityContextHolder.getContext().getAuthentication(); return a==null?"non-disponibile":a.getName(); }
 private String sha256(String value){ try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);} }
}
