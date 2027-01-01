package com.example.gestionale_auto.iva.service;
import com.example.gestionale_auto.iva.dto.*; import com.example.gestionale_auto.iva.model.*; import com.example.gestionale_auto.iva.repository.*;
import lombok.RequiredArgsConstructor; import org.springframework.dao.DataIntegrityViolationException; import org.springframework.http.HttpStatus; import org.springframework.security.core.context.SecurityContextHolder; import org.springframework.stereotype.Service; import org.springframework.transaction.annotation.Transactional; import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal; import java.nio.charset.StandardCharsets; import java.security.MessageDigest; import java.util.HexFormat; import java.util.Objects;
@Service @RequiredArgsConstructor
public class RiconciliazioneAccontiIvaService {
 private final RegistrazioneIvaRepository registrazioni; private final RiconciliazioneAccontoIvaRepository riconciliazioni; private final RegimeIvaVeicoloRepository regimi; private final IdempotenzaOperazioneIvaService idempotenza;
 @Transactional
 public RiconciliazioneAccontoIvaResponse crea(RiconciliazioneAccontoIvaRequest request,String chiave){
  return idempotenza.esegui("RICONCILIAZIONE_ACCONTO",chiave,request,RiconciliazioneAccontoIvaResponse.class,()->creaInterno(request));
 }
 private RiconciliazioneAccontoIvaResponse creaInterno(RiconciliazioneAccontoIvaRequest r){
  if(r.registrazioneAccontoId().equals(r.registrazioneFinaleId())) throw conflict("Acconto e fattura finale devono essere registrazioni distinte.");
  Long first=Math.min(r.registrazioneAccontoId(),r.registrazioneFinaleId()), second=Math.max(r.registrazioneAccontoId(),r.registrazioneFinaleId());
  var locked1=registrazioni.findByIdForUpdate(first).orElseThrow(()->notFound("Registrazione IVA non trovata: "+first));
  var locked2=registrazioni.findByIdForUpdate(second).orElseThrow(()->notFound("Registrazione IVA non trovata: "+second));
  var acconto=registrazioni.findByDocumentoId(locked1.getId().equals(r.registrazioneAccontoId())?locked1.getDocumento().getId():locked2.getDocumento().getId())
      .filter(x->x.getId().equals(r.registrazioneAccontoId())).orElseThrow(()->notFound("Registrazione acconto non trovata."));
  var finale=registrazioni.findByDocumentoId(locked1.getId().equals(r.registrazioneFinaleId())?locked1.getDocumento().getId():locked2.getDocumento().getId())
      .filter(x->x.getId().equals(r.registrazioneFinaleId())).orElseThrow(()->notFound("Registrazione finale non trovata."));
  if(!"TD02".equals(acconto.getTipoDocumentoXml()) && !"TD03".equals(acconto.getTipoDocumentoXml())) throw conflict("La registrazione sorgente deve essere TD02 o TD03.");
  if(!java.util.Set.of("TD01","TD24","TD25").contains(finale.getTipoDocumentoXml())) throw conflict("La registrazione finale deve essere TD01, TD24 o TD25.");
  if(acconto.getStato()!=StatoRegistrazioneIva.VALIDATA && acconto.getStato()!=StatoRegistrazioneIva.CONTABILIZZATA) throw conflict("L'acconto deve essere validato.");
  if(finale.getStato()!=StatoRegistrazioneIva.VALIDATA && finale.getStato()!=StatoRegistrazioneIva.CONTABILIZZATA) throw conflict("La fattura finale deve essere validata.");
  var source=acconto.getRighe().stream().filter(x->x.getId().equals(r.rigaAccontoId())).findFirst().orElseThrow(()->notFound("Riga acconto non appartenente alla registrazione."));
  var target=finale.getRighe().stream().filter(x->x.getId().equals(r.rigaFinaleId())).findFirst().orElseThrow(()->notFound("Riga finale non appartenente alla registrazione."));
  if(source.getAliquotaIva()==null || target.getAliquotaIva()==null || source.getAliquotaIva().compareTo(target.getAliquotaIva())!=0 || !Objects.equals(norm(source.getNatura()),norm(target.getNatura()))) throw conflict("Aliquota/Natura IVA delle righe non coincidono.");
  var regime=regimi.findByAutoId(r.veicoloId()).orElseThrow(()->conflict("Regime IVA del veicolo non presente."));
  if(regime.getStatoVerifica()!=StatoVerificaIva.VALIDATO) throw conflict("Regime IVA del veicolo non validato.");
  BigDecimal imponibile=money(r.imponibile()), imposta=money(r.imposta());
  if(imponibile.signum()<=0 || imposta.signum()<0) throw conflict("Imponibile positivo e imposta non negativa richiesti.");
  String hash=hash(acconto.getId()+":"+source.getId()+":"+finale.getId()+":"+target.getId()+":"+r.veicoloId()+":"+imponibile.toPlainString()+":"+imposta.toPlainString());
  var replay=riconciliazioni.findByHashOperazione(hash); if(replay.isPresent()) return response(replay.get(),acconto.getId(),finale.getId());
  if(riconciliazioni.existsByRigaAccontoIdAndRigaFinaleId(source.getId(),target.getId())) throw conflict("Questa riga acconto è già allocata alla riga finale.");
  BigDecimal usedBase=zero(riconciliazioni.sommaImponibileAcconto(source.getId())), usedTax=zero(riconciliazioni.sommaImpostaAcconto(source.getId()));
  if(usedBase.add(imponibile).compareTo(zero(source.getImponibile()))>0 || usedTax.add(imposta).compareTo(zero(source.getImposta()))>0) throw conflict("Sovra-allocazione: l'importo supera la capienza residua della riga acconto.");
  var entity=new RiconciliazioneAccontoIva(); entity.setRigaAccontoId(source.getId()); entity.setRigaFinaleId(target.getId()); entity.setVeicoloId(r.veicoloId()); entity.setImponibileAllocato(imponibile); entity.setImpostaAllocata(imposta); entity.setHashOperazione(hash);
  String user=SecurityContextHolder.getContext().getAuthentication()==null?"utente-non-identificato":SecurityContextHolder.getContext().getAuthentication().getName();
  entity.setCreataDa(user.substring(0,Math.min(150,user.length())));
  try { return response(riconciliazioni.saveAndFlush(entity),acconto.getId(),finale.getId()); }
  catch(DataIntegrityViolationException duplicate){throw conflict("Allocazione concorrente già registrata: riga acconto non duplicabile.");}
 }
 private RiconciliazioneAccontoIvaResponse response(RiconciliazioneAccontoIva x,Long a,Long f){return new RiconciliazioneAccontoIvaResponse(x.getId(),a,x.getRigaAccontoId(),f,x.getRigaFinaleId(),x.getVeicoloId(),x.getImponibileAllocato(),x.getImpostaAllocata(),x.getCreataIl());}
 private BigDecimal money(BigDecimal x){return x.setScale(2,java.math.RoundingMode.UNNECESSARY);} private BigDecimal zero(BigDecimal x){return x==null?BigDecimal.ZERO:x;}
 private String norm(String x){return x==null||x.isBlank()?null:x.trim().toUpperCase(java.util.Locale.ROOT);}
 private String hash(String x){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(x.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
 private ResponseStatusException conflict(String m){return new ResponseStatusException(HttpStatus.CONFLICT,m);} private ResponseStatusException notFound(String m){return new ResponseStatusException(HttpStatus.NOT_FOUND,m);}
}