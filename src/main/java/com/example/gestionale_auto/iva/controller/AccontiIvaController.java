package com.example.gestionale_auto.iva.controller;
import com.example.gestionale_auto.iva.dto.*; import com.example.gestionale_auto.iva.service.*; import jakarta.validation.Valid; import lombok.RequiredArgsConstructor; import org.springframework.http.HttpStatus; import org.springframework.http.MediaType; import org.springframework.web.bind.annotation.*; import org.springframework.web.multipart.MultipartFile; import java.io.IOException; import java.time.LocalDate; import java.util.List;
@RestController @RequestMapping("/api/iva/acconti") @RequiredArgsConstructor
public class AccontiIvaController {
 private final RiconciliazioneAccontiIvaService riconciliazioni; private final ProvaPagamentoDocumentoService prove;
 @PostMapping("/riconciliazioni") @ResponseStatus(HttpStatus.CREATED)
 public RiconciliazioneAccontoIvaResponse riconcilia(@Valid @RequestBody RiconciliazioneAccontoIvaRequest request,@RequestHeader("Idempotency-Key") String key){return riconciliazioni.crea(request,key);}
 @PostMapping(value="/documenti/{documentoId}/prove-pagamento",consumes=MediaType.MULTIPART_FORM_DATA_VALUE) @ResponseStatus(HttpStatus.CREATED)
 public ProvaPagamentoDocumentoResponse registraProva(@PathVariable Long documentoId,@RequestPart("dataPagamento") LocalDate dataPagamento,@RequestPart("riferimentoTransazione") String riferimento,@RequestPart("file") MultipartFile file)throws IOException{return prove.registra(documentoId,dataPagamento,riferimento,file);}
 @GetMapping("/documenti/{documentoId}/prove-pagamento") public List<ProvaPagamentoDocumentoResponse> prove(@PathVariable Long documentoId){return prove.elenco(documentoId);}
}