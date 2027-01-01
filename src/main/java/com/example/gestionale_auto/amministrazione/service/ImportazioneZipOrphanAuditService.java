package com.example.gestionale_auto.amministrazione.service;
import com.example.gestionale_auto.amministrazione.dto.OrphanScanResponse;
import com.example.gestionale_auto.amministrazione.model.ImportazioneZipOrphanScan;
import com.example.gestionale_auto.amministrazione.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.gestionale_auto.service.R2StorageService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service; import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.core.context.SecurityContextHolder;
import java.nio.charset.StandardCharsets; import java.security.MessageDigest; import java.util.*;

@Service @RequiredArgsConstructor
public class ImportazioneZipOrphanAuditService {
 private final ImportazioneZipOrphanScanRepository scans;
 private final ImportazioneDocumentaleRepository importazioni;
 private final com.example.gestionale_auto.amministrazione.repository.AllegatoAmministrativoRepository allegati;
 private final com.example.gestionale_auto.iva.repository.ProvaPagamentoDocumentoRepository provePagamento;
 private final ObjectMapper mapper;
 private final ObjectProvider<R2StorageService> r2Storage;
 @Transactional public OrphanScanResponse dryRunStorage(){
  R2StorageService r2=r2Storage.getIfAvailable();
  if(r2==null)throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Inventario R2 non disponibile: dry-run non eseguito.");
  List<String> keys=r2.listPrivateDocumentKeys().stream().map(k->"r2:"+k).toList();
  return dryRun(keys);
 }
 @Transactional public OrphanScanResponse dryRun(List<String> objects){
  Set<String> supplied=new TreeSet<>(); if(objects!=null)for(String p:objects)if(p!=null&&!p.isBlank())supplied.add(p.trim());
  Set<String> refs=new HashSet<>(); importazioni.findAll().stream().map(x->x.getPercorsoStorage()).filter(Objects::nonNull).forEach(refs::add); allegati.findAll().stream().map(x->x.getPercorsoStorage()).filter(Objects::nonNull).forEach(refs::add); provePagamento.findAll().stream().map(x->x.getPercorsoProva()).filter(Objects::nonNull).forEach(refs::add);
  List<String> candidates=supplied.stream().filter(p->!refs.contains(p)).toList();
  Map<String,Object> report=new LinkedHashMap<>();report.put("scope","importazioni_documentali.percorso_storage + admin_documenti_allegati.percorso_storage + iva_prove_pagamento_documento.percorso_prova");report.put("oggettiScansionati",supplied.size());report.put("riferimentiDb",refs.size());report.put("candidatiOrfani",candidates);report.put("cancellazioniEseguite",false);
  try{
   String json=mapper.writeValueAsString(report);String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.getBytes(StandardCharsets.UTF_8)));
   var a=SecurityContextHolder.getContext().getAuthentication();String user=a==null?"sistema":a.getName();
   ImportazioneZipOrphanScan row=new ImportazioneZipOrphanScan();row.setOperatore(user.substring(0,Math.min(150,user.length())));
   row.setOggettiScansionati(supplied.size());row.setRiferimentiDb(refs.size());row.setCandidatiOrfani(candidates.size());row.setReportSha256(hash);row.setReportJson(json);
   row=scans.saveAndFlush(row);return new OrphanScanResponse(row.getId(),row.getCreataIl(),row.getOggettiScansionati(),row.getRiferimentiDb(),row.getCandidatiOrfani(),candidates,false);
  }catch(Exception e){throw new IllegalStateException("Impossibile registrare il report dry-run orphan.",e);}
 }
 @Transactional(readOnly=true) public List<OrphanScanResponse> elenco(){return scans.findAll().stream().sorted(Comparator.comparing(ImportazioneZipOrphanScan::getCreataIl).reversed()).map(x->{
  try{var n=mapper.readTree(x.getReportJson());List<String> p=new ArrayList<>();n.path("candidatiOrfani").forEach(v->p.add(v.asText()));return new OrphanScanResponse(x.getId(),x.getCreataIl(),x.getOggettiScansionati(),x.getRiferimentiDb(),x.getCandidatiOrfani(),p,false);}catch(Exception e){throw new IllegalStateException(e);}
 }).toList();}
}