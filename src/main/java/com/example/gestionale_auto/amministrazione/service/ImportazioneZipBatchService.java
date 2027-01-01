package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.model.*;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneCodaView;
import com.example.gestionale_auto.amministrazione.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.io.IOException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Checkpoint ZIP: il client può ripresentare lo stesso archivio dopo un'interruzione.
 * Le entry COMPLETATA/IGNORATA non vengono reinserite; ERRORE viene ritentata.
 */
@Service
public class ImportazioneZipBatchService {
 private static final Duration LEASE=Duration.ofMinutes(3);
 private final ImportazioneZipBatchRepository batches;
 private final ImportazioneZipBatchVoceRepository voci;
 private final ImportazioneZipService zip;
 private final CodaImportazioniService coda;
 private final TransactionTemplate tx;
 public ImportazioneZipBatchService(ImportazioneZipBatchRepository batches,ImportazioneZipBatchVoceRepository voci,ImportazioneZipService zip,CodaImportazioniService coda,org.springframework.transaction.PlatformTransactionManager manager){this.batches=batches;this.voci=voci;this.zip=zip;this.coda=coda;this.tx=new TransactionTemplate(manager);}

 public Risultato processa(MultipartFile archivio) throws IOException {
  if(archivio==null||archivio.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Archivio ZIP assente.");
  if(archivio.getSize()>20L*1024*1024) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"Archivio ZIP oltre 20 MB.");
  String filename=archivio.getOriginalFilename()==null?"archivio.zip":archivio.getOriginalFilename();
  if(!filename.toLowerCase(java.util.Locale.ROOT).endsWith(".zip")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Caricare un archivio ZIP.");
  String hash=sha256(archivio); String token=UUID.randomUUID().toString();
  final ImportazioneZipBatch batch=acquisisciBatch(hash,archivio,token);
  if(batch==null) throw new ResponseStatusException(HttpStatus.CONFLICT,"Batch ZIP già in elaborazione da un altro worker: riprovare dopo la scadenza lease.");
  try {
   zip.processa(archivio,voce->{
    boolean daProcessare=tx.execute(s->{
     ImportazioneZipBatch locked=batches.findByIdForUpdate(batch.getId()).orElseThrow();
     verificaLease(locked,token);
     var esistente=voci.findByBatchIdAndPercorsoEntry(batch.getId(),voce.percorsoEntry()).orElse(null);
     if(esistente!=null && ("COMPLETATA".equals(esistente.getStato())||"IGNORATA".equals(esistente.getStato()))) return false;
     ImportazioneZipBatchVoce row=esistente==null?new ImportazioneZipBatchVoce():esistente;
     row.setBatch(locked);row.setPercorsoEntry(voce.percorsoEntry());row.setNomeOriginale(voce.nomeFile());
     row.setTentativi(row.getTentativi()+1);row.setStato("IN_ELABORAZIONE");row.setErrore(null);
     voci.saveAndFlush(row); locked.setLeaseScadeIl(Instant.now().plus(LEASE));batches.save(locked);return true;
    });
    if(!daProcessare) return;
    ImportazioneCodaView queued=(voce.preview()==null||voce.file()==null)?null:coda.acquisisciZipEntry(voce,hash);
    String entryHash=voce.file()==null?null:sha256Unchecked(voce.file());
    tx.execute(s->{
     ImportazioneZipBatch locked=batches.findByIdForUpdate(batch.getId()).orElseThrow();verificaLease(locked,token);
     ImportazioneZipBatchVoce row=voci.findByBatchIdAndPercorsoEntry(batch.getId(),voce.percorsoEntry()).orElseThrow();
     row.setSha256Entry(entryHash);row.setImportazioneId(queued==null?null:queued.id());
     row.setErrore(queued==null?voce.errore():queued.errore());
     row.setStato(queued!=null&&queued.errore()==null?"COMPLETATA":"ERRORE");voci.save(row);
     locked.setVociCompletate((int)voci.countByBatchIdAndStato(batch.getId(),"COMPLETATA"));
     locked.setVociErrore((int)voci.countByBatchIdAndStato(batch.getId(),"ERRORE"));
     locked.setTotaleVoci((int)voci.countByBatchIdAndStato(batch.getId(),"COMPLETATA")
        +(int)voci.countByBatchIdAndStato(batch.getId(),"ERRORE")
        +(int)voci.countByBatchIdAndStato(batch.getId(),"IGNORATA"));
     locked.setLeaseScadeIl(Instant.now().plus(LEASE));batches.save(locked);return null;
    });
   });
   return tx.execute(s->{
    ImportazioneZipBatch locked=batches.findByIdForUpdate(batch.getId()).orElseThrow();verificaLease(locked,token);
    locked.setStato(locked.getVociErrore()>0?"COMPLETATO_CON_ERRORI":"COMPLETATO");
    locked.setLeaseToken(null);locked.setLeaseScadeIl(null);batches.save(locked);
    return new Risultato(locked.getId(),locked.getHashArchivio(),locked.getStato(),locked.getTotaleVoci(),locked.getVociCompletate(),locked.getVociErrore(),true);
   });
  } catch(Exception e) {
   tx.execute(s->{ImportazioneZipBatch locked=batches.findByIdForUpdate(batch.getId()).orElse(null);
    if(locked!=null&&token.equals(locked.getLeaseToken())){locked.setStato("INTERROTTO");locked.setUltimoErrore(e.getClass().getSimpleName());locked.setLeaseToken(null);locked.setLeaseScadeIl(null);batches.save(locked);}return null;});
   if(e instanceof IOException io) throw io;
   if(e instanceof RuntimeException re) throw re;
   throw new IllegalStateException(e);
  }
 }

 public java.util.List<com.example.gestionale_auto.amministrazione.dto.ImportazioneZipBatchVoceResponse> voci(Long id){
  if(!batches.existsById(id))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Batch ZIP non trovato.");
  return voci.findAllByBatchIdOrderByIdAsc(id).stream().map(v->
   new com.example.gestionale_auto.amministrazione.dto.ImportazioneZipBatchVoceResponse(v.getId(),v.getPercorsoEntry(),v.getNomeOriginale(),v.getSha256Entry(),v.getStato(),v.getImportazioneId(),v.getErrore(),v.getTentativi(),v.getModificataIl())).toList();
 }
 public StatoBatch stato(Long id){
  ImportazioneZipBatch b=batches.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Batch ZIP non trovato."));
  return new StatoBatch(b.getId(),b.getHashArchivio(),b.getStato(),b.getTotaleVoci(),b.getVociCompletate(),b.getVociErrore(),b.getVociIgnorate(),b.getLeaseScadeIl(),b.getUltimoErrore());
 }
 private ImportazioneZipBatch acquisisciBatch(String hash,MultipartFile file,String token){
  try { return tx.execute(s->acquisisci(hash,file,token)); }
  catch(DataIntegrityViolationException duplicateArchiveRace) {
   // Unique hash constraint serializes simultaneous first uploads; retry lookup in a fresh transaction.
   return tx.execute(s->acquisisci(hash,file,token));
  }
 }
 private ImportazioneZipBatch acquisisci(String hash,MultipartFile file,String token){
  ImportazioneZipBatch batch=batches.findByHashArchivio(hash).orElseGet(()->{
   ImportazioneZipBatch b=new ImportazioneZipBatch();b.setHashArchivio(hash);String nome=file.getOriginalFilename()==null?"archivio.zip":file.getOriginalFilename();b.setNomeOriginale(nome.substring(0,Math.min(255,nome.length())));
   b.setDimensioneBytes(file.getSize());b.setPercorsoArchivio("reupload-required:"+hash);b.setStato("IN_ATTESA");
   b.setCreatoDa(utente());return batches.saveAndFlush(b);
  });
  batch=batches.findByIdForUpdate(batch.getId()).orElseThrow();
  if(batch.getLeaseToken()!=null&&batch.getLeaseScadeIl()!=null&&batch.getLeaseScadeIl().isAfter(Instant.now()))return null;
  batch.setLeaseToken(token);batch.setLeaseScadeIl(Instant.now().plus(LEASE));batch.setStato("IN_ELABORAZIONE");batch.setUltimoErrore(null);
  return batches.saveAndFlush(batch);
 }
 private void verificaLease(ImportazioneZipBatch b,String token){
  if(!token.equals(b.getLeaseToken())||b.getLeaseScadeIl()==null||!b.getLeaseScadeIl().isAfter(Instant.now()))
   throw new ResponseStatusException(HttpStatus.CONFLICT,"Lease batch ZIP scaduto o acquisito da un altro worker.");
 }
 private String sha256(MultipartFile file) throws IOException {try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file.getBytes()));}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 private String sha256Unchecked(MultipartFile file){try{return sha256(file);}catch(IOException e){throw new IllegalStateException("Impossibile calcolare hash entry ZIP",e);}}
 private String utente(){var a=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();String name=a==null?null:a.getName();return name==null||name.isBlank()?"sistema":name.substring(0,Math.min(150,name.length()));}
 public record Risultato(Long batchId,String hashArchivio,String stato,int vociTotali,int completate,int errori,boolean revisioneManualeRichiesta){}
 public record StatoBatch(Long batchId,String hashArchivio,String stato,int vociTotali,int completate,int errori,int ignorate,Instant leaseScadeIl,String ultimoErrore){}
}
