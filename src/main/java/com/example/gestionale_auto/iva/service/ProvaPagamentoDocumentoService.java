package com.example.gestionale_auto.iva.service;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository; import com.example.gestionale_auto.amministrazione.service.StorageDocumentiService; import com.example.gestionale_auto.iva.dto.ProvaPagamentoDocumentoResponse; import com.example.gestionale_auto.iva.model.ProvaPagamentoDocumento; import com.example.gestionale_auto.iva.repository.ProvaPagamentoDocumentoRepository; import com.fasterxml.jackson.databind.JsonNode; import com.fasterxml.jackson.databind.ObjectMapper; import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus; import org.springframework.security.authentication.AnonymousAuthenticationToken; import org.springframework.security.core.Authentication; import org.springframework.security.core.context.SecurityContextHolder; import org.springframework.stereotype.Service; import org.springframework.transaction.annotation.Transactional; import org.springframework.web.multipart.MultipartFile; import org.springframework.web.server.ResponseStatusException;
import java.security.MessageDigest; import java.time.LocalDate; import java.util.HexFormat; import java.util.List; import java.util.Locale;
@Service @RequiredArgsConstructor
public class ProvaPagamentoDocumentoService {
 private final DocumentoAmministrativoRepository documenti; private final ProvaPagamentoDocumentoRepository prove; private final StorageDocumentiService storage; private final ObjectMapper mapper;
 @Transactional public ProvaPagamentoDocumentoResponse registra(Long documentoId,LocalDate dataPagamento,String riferimento,MultipartFile file) throws java.io.IOException {
  var doc=documenti.findByIdForUpdate(documentoId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Documento non trovato."));
  String tipo=tipo(doc.getDatiEstratti()); if(!"TD02".equals(tipo)&&!"TD03".equals(tipo)) throw new ResponseStatusException(HttpStatus.CONFLICT,"La prova pagamento strutturata è prevista per documenti TD02/TD03.");
  if(dataPagamento==null||dataPagamento.isAfter(LocalDate.now())) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Indicare una data pagamento effettiva non futura.");
  if(riferimento==null||riferimento.isBlank()||riferimento.trim().length()>160) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Riferimento transazione obbligatorio (massimo 160 caratteri).");
  if(file==null||file.isEmpty()) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Allegare la prova documentale del pagamento.");
  Authentication auth=SecurityContextHolder.getContext().getAuthentication(); if(auth==null||!auth.isAuthenticated()||auth instanceof AnonymousAuthenticationToken) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Operatore autenticato obbligatorio.");
  byte[] bytes=file.getBytes(); String hash; try{hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(Exception e){throw new IllegalStateException(e);}
  String path=storage.salva(file);
  try {var p=new ProvaPagamentoDocumento();p.setDocumentoId(documentoId);p.setDataPagamento(dataPagamento);p.setRiferimentoTransazione(riferimento.trim());p.setSha256Prova(hash);p.setPercorsoProva(path);String user=auth.getName();p.setOperatore(user.substring(0,Math.min(150,user.length())));return response(prove.saveAndFlush(p));}
  catch(RuntimeException e){storage.elimina(path);throw e;}
 }
 @Transactional(readOnly=true) public List<ProvaPagamentoDocumentoResponse> elenco(Long id){if(!documenti.existsById(id))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Documento non trovato.");return prove.findAllByDocumentoIdOrderByDataPagamentoDescIdDesc(id).stream().map(this::response).toList();}
 private String tipo(String raw){try{JsonNode n=mapper.readTree(raw);return n.path("campiDocumento").path("tipoDocumento").asText(n.path("tipoDocumentoXml").asText("")).toUpperCase(Locale.ROOT);}catch(Exception e){return "";}}
 private ProvaPagamentoDocumentoResponse response(ProvaPagamentoDocumento p){return new ProvaPagamentoDocumentoResponse(p.getId(),p.getDocumentoId(),p.getDataPagamento(),p.getRiferimentoTransazione(),p.getSha256Prova(),p.getOperatore(),p.getCreataIl());}
}