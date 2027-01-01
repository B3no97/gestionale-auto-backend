package com.example.gestionale_auto.iva.service;
import com.example.gestionale_auto.iva.dto.*; import com.example.gestionale_auto.iva.model.*; import com.example.gestionale_auto.iva.repository.*; import com.fasterxml.jackson.databind.JsonNode; import com.fasterxml.jackson.databind.ObjectMapper; import com.example.gestionale_auto.iva.repository.ProvaPagamentoDocumentoRepository;
import lombok.RequiredArgsConstructor; import org.springframework.dao.DataIntegrityViolationException; import org.springframework.http.HttpStatus; import org.springframework.security.core.context.SecurityContextHolder; import org.springframework.stereotype.Service; import org.springframework.transaction.annotation.Transactional; import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal; import java.nio.charset.StandardCharsets; import java.security.MessageDigest; import java.util.HexFormat; import java.util.Objects;
@Service @RequiredArgsConstructor
public class RiconciliazioneAccontiIvaService {
 private final RegistrazioneIvaRepository registrazioni; private final RiconciliazioneAccontoIvaRepository riconciliazioni; private final RegimeIvaVeicoloRepository regimi; private final IdempotenzaOperazioneIvaService idempotenza; private final ProvaPagamentoDocumentoRepository prove; private final ObjectMapper mapper;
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
  if(!prove.existsByDocumentoId(acconto.getDocumento().getId())) throw conflict("Acconto TD02/TD03 senza prova strutturata del pagamento.");
  if(acconto.getStato()!=StatoRegistrazioneIva.VALIDATA && acconto.getStato()!=StatoRegistrazioneIva.CONTABILIZZATA) throw conflict("L'acconto deve essere validato.");
  if(finale.getStato()!=StatoRegistrazioneIva.VALIDATA && finale.getStato()!=StatoRegistrazioneIva.CONTABILIZZATA) throw conflict("La fattura finale deve essere validata.");
  var source=acconto.getRighe().stream().filter(x->x.getId().equals(r.rigaAccontoId())).findFirst().orElseThrow(()->notFound("Riga acconto non appartenente alla registrazione."));
  var target=finale.getRighe().stream().filter(x->x.getId().equals(r.rigaFinaleId())).findFirst().orElseThrow(()->notFound("Riga finale non appartenente alla registrazione."));
  if(source.getAliquotaIva()==null || target.getAliquotaIva()==null || source.getAliquotaIva().compareTo(target.getAliquotaIva())!=0 || !Objects.equals(norm(source.getNatura()),norm(target.getNatura()))) throw conflict("Aliquota/Natura IVA delle righe non coincidono.");
  verificaVeicolo(acconto,source,r.veicoloId());
  verificaVeicolo(finale,target,r.veicoloId());
  var regime=regimi.findByAutoId(r.veicoloId()).orElseThrow(()->conflict("Regime IVA del veicolo non presente."));
  if(regime.getStatoVerifica()!=StatoVerificaIva.VALIDATO) throw conflict("Regime IVA del veicolo non validato.");
  BigDecimal imponibile=money(r.imponibile()), imposta=money(r.imposta());
  if(imponibile.signum()<=0 || imposta.signum()<0) throw conflict("Imponibile positivo e imposta non negativa richiesti.");
  String hash=hash(acconto.getId()+":"+source.getId()+":"+finale.getId()+":"+target.getId()+":"+r.veicoloId()+":"+imponibile.toPlainString()+":"+imposta.toPlainString());
  var replay=riconciliazioni.findByHashOperazione(hash); if(replay.isPresent()) return response(replay.get(),acconto.getId(),finale.getId());
  if(riconciliazioni.existsByRigaAccontoIdAndRigaFinaleId(source.getId(),target.getId())) throw conflict("Questa riga acconto è già allocata alla riga finale.");
  BigDecimal usedBase=zero(riconciliazioni.sommaImponibileAcconto(source.getId())), usedTax=zero(riconciliazioni.sommaImpostaAcconto(source.getId()));
  verificaCapienza(zero(source.getImponibile()),zero(source.getImposta()),usedBase,usedTax,imponibile,imposta);
  verificaStornoXml(acconto,finale,source,r.imponibile(),r.imposta());
  var entity=new RiconciliazioneAccontoIva(); entity.setRigaAccontoId(source.getId()); entity.setRigaFinaleId(target.getId()); entity.setVeicoloId(r.veicoloId()); entity.setImponibileAllocato(imponibile); entity.setImpostaAllocata(imposta); entity.setHashOperazione(hash);
  String user=SecurityContextHolder.getContext().getAuthentication()==null?"utente-non-identificato":SecurityContextHolder.getContext().getAuthentication().getName();
  entity.setCreataDa(user.substring(0,Math.min(150,user.length())));
  try { return response(riconciliazioni.saveAndFlush(entity),acconto.getId(),finale.getId()); }
  catch(DataIntegrityViolationException duplicate){throw conflict("Allocazione concorrente già registrata: riga acconto non duplicabile.");}
 }
 static void verificaCapienza(BigDecimal capBase,BigDecimal capTax,BigDecimal usedBase,BigDecimal usedTax,BigDecimal requestedBase,BigDecimal requestedTax) {
  if(usedBase.add(requestedBase).compareTo(capBase)>0 || usedTax.add(requestedTax).compareTo(capTax)>0)
   throw new ResponseStatusException(HttpStatus.CONFLICT,"Sovra-allocazione: l'importo supera la capienza residua della riga acconto.");
 }
 private void verificaVeicolo(RegistrazioneIva registration,RigaRegistrazioneIva row,Long vehicleId) {
  try {
   JsonNode root=mapper.readTree(registration.getDocumento().getDatiEstratti());
   JsonNode lines=root.path("revisioneIva").path("righe"); boolean match=false;
   for(JsonNode line:lines) if(line.path("numeroRiga").asInt(-1)==row.getNumeroRiga() && line.path("veicoloId").asText("").equals(vehicleId.toString())) {match=true;break;}
   if(!match) throw conflict("Veicolo non verificabile sulla riga IVA della revisione confermata.");
  } catch(ResponseStatusException e){throw e;} catch(Exception e){throw conflict("Snapshot revisione IVA del veicolo non verificabile.");}
 }
 private void verificaStornoXml(RegistrazioneIva acconto,RegistrazioneIva finale,RigaRegistrazioneIva source,BigDecimal base,BigDecimal tax) {
  try {
   JsonNode root=mapper.readTree(finale.getDocumento().getDatiEstratti());
   JsonNode linked=root.path("campiDocumento").path("datiGeneraliCompleti").path("DatiGeneraliDocumento").path("DatiFattureCollegate");
   if(linked.isMissingNode()||linked.isNull()) linked=root.path("campiDocumento").path("xmlCompleto").path("FatturaElettronicaBody").path("DatiGenerali").path("DatiGeneraliDocumento").path("DatiFattureCollegate");
   String number=acconto.getDocumento().getNumeroDocumento();
   String date=acconto.getDocumento().getDataDocumento()==null?"":acconto.getDocumento().getDataDocumento().toString();
   if(!containsInvoiceReference(linked,number,date)) throw conflict("Fattura finale priva di riferimento XML verificabile alla fattura acconto.");
   JsonNode lines=root.path("campiDocumento").path("datiBeniServiziCompleti").path("DettaglioLinee");
   if(lines.isMissingNode()||lines.isNull()) throw conflict("Fattura finale priva di DettaglioLinee XML per verificare lo storno acconto.");
   java.util.List<JsonNode> all=new java.util.ArrayList<>(); if(lines.isArray())lines.forEach(all::add);else if(lines.isObject())all.add(lines);
   BigDecimal negBase=BigDecimal.ZERO.setScale(2),negTax=BigDecimal.ZERO.setScale(2);
   for(JsonNode line:all){
    String description=line.path("Descrizione").asText(line.path("descrizione").asText("")).toLowerCase(java.util.Locale.ROOT);
    String priceText=line.path("PrezzoTotale").asText(line.path("prezzoTotale").asText(""));
    if(priceText.isBlank()||!description.contains(number.toLowerCase(java.util.Locale.ROOT))||!(description.contains("acconto")||description.contains("anticipo")))continue;
    BigDecimal price;try{price=new BigDecimal(priceText);}catch(NumberFormatException e){continue;} if(price.signum()>=0)continue;
    String rateText=line.path("AliquotaIVA").asText(line.path("aliquotaIva").asText(""));
    String nature=norm(line.path("Natura").asText(line.path("natura").asText(null)));
    if(source.getAliquotaIva()!=null && (rateText.isBlank()||new BigDecimal(rateText).compareTo(source.getAliquotaIva())!=0||!Objects.equals(norm(source.getNatura()),nature)))continue;
    if(source.getAliquotaIva()==null&&!Objects.equals(norm(source.getNatura()),nature))continue;
    BigDecimal amount=price.abs().setScale(2,java.math.RoundingMode.UNNECESSARY);
    negBase=negBase.add(amount);
    if(source.getAliquotaIva()!=null)negTax=negTax.add(amount.multiply(source.getAliquotaIva()).divide(new BigDecimal("100"),2,java.math.RoundingMode.HALF_UP));
   }
   if(negBase.compareTo(money(base))!=0||negTax.compareTo(money(tax))!=0) throw conflict("Storno acconto XML non quadrato con l'allocazione richiesta.");
   if(!root.path("campiDocumento").path("quadraturaIva").path("coerente").asBoolean(false)) throw conflict("Quadratura IVA XML finale non confermata.");
  } catch(ResponseStatusException e){throw e;} catch(Exception e){throw conflict("Impossibile verificare lo storno XML dell'acconto nella fattura finale.");}
 }
 private boolean containsInvoiceReference(JsonNode node,String number,String date){
  if(node==null||node.isMissingNode()||node.isNull()||number==null||number.isBlank())return false;
  if(node.isArray()){for(JsonNode child:node)if(containsInvoiceReference(child,number,date))return true;return false;}
  if(node.isObject()){
   String id=node.path("IdDocumento").asText(node.path("idDocumento").asText(""));
   String d=node.path("Data").asText(node.path("data").asText(""));
   if(number.equals(id)&&(date.isBlank()||date.equals(d)))return true;
   var fields=node.fields();while(fields.hasNext())if(containsInvoiceReference(fields.next().getValue(),number,date))return true;
  }return false;
 }
 private RiconciliazioneAccontoIvaResponse response(RiconciliazioneAccontoIva x,Long a,Long f){return new RiconciliazioneAccontoIvaResponse(x.getId(),a,x.getRigaAccontoId(),f,x.getRigaFinaleId(),x.getVeicoloId(),x.getImponibileAllocato(),x.getImpostaAllocata(),x.getCreataIl());}
 private BigDecimal money(BigDecimal x){return x.setScale(2,java.math.RoundingMode.UNNECESSARY);} private BigDecimal zero(BigDecimal x){return x==null?BigDecimal.ZERO:x;}
 private String norm(String x){return x==null||x.isBlank()?null:x.trim().toUpperCase(java.util.Locale.ROOT);}
 private String hash(String x){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(x.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
 private ResponseStatusException conflict(String m){return new ResponseStatusException(HttpStatus.CONFLICT,m);} private ResponseStatusException notFound(String m){return new ResponseStatusException(HttpStatus.NOT_FOUND,m);}
}