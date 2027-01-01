package com.example.gestionale_auto.iva.controller;

import com.example.gestionale_auto.iva.dto.*;
import com.example.gestionale_auto.iva.service.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/iva")
@RequiredArgsConstructor
public class FiscaleAvanzatoIvaController {
    private final LiquidazionePeriodicaIvaService liquidazioni;
    private final GestioneF24AnnualeService gestione;
    private final MovimentoF24Service movimenti;
    private final IdempotenzaOperazioneIvaService idempotenza;

    @PostMapping("/liquidazioni-periodiche/{id}/rettifiche")
    @PreAuthorize("hasRole('USER')")
    public RettificheLiquidazioneIvaResponse rettifica(@PathVariable Long id,
            @Valid @RequestBody MotivoIvaRequest request,
            @RequestHeader(value="Idempotency-Key", required=false) String key) {
        String scope="IVA_RETTIFICA:"+id;
        Map<String,Object> payload=Map.of("liquidazioneId",id,"motivo",request.motivo()==null?"":request.motivo());
        return idempotenza.esegui(scope,keyOrDerive(key,scope,payload),payload,
            RettificheLiquidazioneIvaResponse.class,
            ()->new RettificheLiquidazioneIvaResponse(liquidazioni.rettifica(id,request.motivo())));
    }

    @PostMapping("/liquidazioni-periodiche/{id}/differimento")
    @PreAuthorize("hasRole('USER')")
    public DifferimentoIvaResponse differimento(@PathVariable Long id,
            @RequestHeader(value="Idempotency-Key", required=false) String key) {
        String scope="IVA_DIFFERIMENTO:"+id; Map<String,Object> payload=Map.of("liquidazioneId",id);
        return idempotenza.esegui(scope,keyOrDerive(key,scope,payload),payload,DifferimentoIvaResponse.class,
            ()->gestione.registraDifferimento(id));
    }

    @PostMapping("/riconciliazioni-annuali")
    @PreAuthorize("hasRole('USER')")
    public RiconciliazioneAnnualeIvaResponse riconciliazioneAnnuale(
            @Valid @RequestBody ConfermaRiconciliazioneAnnualeIvaRequest request,
            @RequestHeader(value="Idempotency-Key", required=false) String key) {
        String scope="IVA_RICONCILIAZIONE_ANNUALE:"+request.anno();
        return idempotenza.esegui(scope,keyOrDerive(key,scope,request),request,
            RiconciliazioneAnnualeIvaResponse.class,()->gestione.confermaRiconciliazioneAnnuale(request));
    }

    @PostMapping("/riconciliazioni-annuali/{anno}/f24-6099")
    @PreAuthorize("hasRole('USER')")
    public PropostaF24AnnualeIvaResponse proposta6099(@PathVariable Integer anno,
            @RequestHeader(value="Idempotency-Key", required=false) String key) {
        String scope="IVA_F24_6099:"+anno; Map<String,Object> payload=Map.of("anno",anno);
        return idempotenza.esegui(scope,keyOrDerive(key,scope,payload),payload,
            PropostaF24AnnualeIvaResponse.class,()->gestione.generaPropostaSaldoAnnuale(anno));
    }

    @PostMapping("/f24/6035/proposta")
    @PreAuthorize("hasRole('USER')")
    public PropostaF24AnnualeIvaResponse proposta6035(@Valid @RequestBody PropostaAccontoIvaRequest request,
            @RequestHeader(value="Idempotency-Key", required=false) String key) {
        String scope="IVA_F24_6035:"+request.annoRiferimento();
        return idempotenza.esegui(scope,keyOrDerive(key,scope,request),request,
            PropostaF24AnnualeIvaResponse.class,()->gestione.generaPropostaAcconto(request));
    }

    @PostMapping("/liquidazioni-periodiche/{id}/f24-proposta")
    @PreAuthorize("hasRole('USER')")
    public PropostaF24IvaResponse propostaTrimestrale(@PathVariable Long id,
            @RequestHeader(value="Idempotency-Key", required=false) String key) {
        String scope="IVA_F24_PROPOSTA:"+id; Map<String,Object> payload=Map.of("liquidazioneId",id);
        return idempotenza.esegui(scope,keyOrDerive(key,scope,payload),payload,
            PropostaF24IvaResponse.class,()->movimenti.generaPropostaDaLiquidazione(id));
    }

    private String keyOrDerive(String supplied,String scope,Object payload) {
        if(supplied!=null&&!supplied.isBlank()) return supplied.trim();
        try { byte[] bytes=MessageDigest.getInstance("SHA-256").digest((scope+":"+payload).getBytes(StandardCharsets.UTF_8));
            return "auto-"+HexFormat.of().formatHex(bytes).substring(0,40);
        } catch(Exception e) { throw new IllegalStateException("Impossibile derivare chiave idempotenza.",e); }
    }
}