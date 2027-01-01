package com.example.gestionale_auto.iva.controller;
import com.example.gestionale_auto.iva.dto.*; import com.example.gestionale_auto.iva.service.*; import jakarta.validation.Valid; import lombok.RequiredArgsConstructor; import org.springframework.http.HttpStatus; import org.springframework.http.MediaType; import org.springframework.web.bind.annotation.*; import org.springframework.web.multipart.MultipartFile; import java.io.IOException; import java.time.LocalDate; import java.util.List;
@RestController @RequestMapping("/api/iva/acconti") @RequiredArgsConstructor
public class AccontiIvaController {
 private final RiconciliazioneAccontiIvaService riconciliazioni; private final ProvaPagamentoDocumentoService prove; private final IdempotenzaOperazioneIvaService idempotenza;
 @PostMapping("/riconciliazioni") @ResponseStatus(HttpStatus.CREATED)
 public RiconciliazioneAccontoIvaResponse riconcilia(@Valid @RequestBody RiconciliazioneAccontoIvaRequest request,@RequestHeader("Idempotency-Key") String key){return riconciliazioni.crea(request,key);}
 @PostMapping(value="/documenti/{documentoId}/prove-pagamento",consumes=MediaType.MULTIPART_FORM_DATA_VALUE) @ResponseStatus(HttpStatus.CREATED)
 public ProvaPagamentoDocumentoResponse registraProva(@PathVariable Long documentoId,@RequestPart("dataPagamento") LocalDate dataPagamento,@RequestPart("riferimentoTransazione") String riferimento,@RequestPart("file") MultipartFile file,@RequestHeader("Idempotency-Key") String key)throws IOException{
  if(file==null||file.isEmpty())throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,"File prova pagamento mancante.");
  if(file.getSize()>15L*1024*1024)throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.PAYLOAD_TOO_LARGE,"Prova pagamento oltre il limite di 15 MB.");
  String fileHash;
  try{fileHash=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(file.getBytes()));}
  catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
  java.util.Map<String,Object> payload=new java.util.LinkedHashMap<>();payload.put("documentoId",documentoId);payload.put("dataPagamento",dataPagamento);payload.put("riferimentoTransazione",riferimento);payload.put("sha256File",fileHash);
  return idempotenza.esegui("IVA_PROVA_PAGAMENTO:"+documentoId,key,payload,ProvaPagamentoDocumentoResponse.class,()->{
   try{return prove.registra(documentoId,dataPagamento,riferimento,file);}catch(IOException e){throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_GATEWAY,"Caricamento prova pagamento non completato.",e);}
  });
 }
 @GetMapping("/documenti/{documentoId}/prove-pagamento") public List<ProvaPagamentoDocumentoResponse> prove(@PathVariable Long documentoId){return prove.elenco(documentoId);}
}