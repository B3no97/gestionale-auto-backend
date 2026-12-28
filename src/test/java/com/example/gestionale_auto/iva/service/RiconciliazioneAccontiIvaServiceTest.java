package com.example.gestionale_auto.iva.service;

import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.iva.dto.RiconciliazioneAccontoIvaRequest;
import com.example.gestionale_auto.iva.model.*;
import com.example.gestionale_auto.iva.repository.*;
import com.example.gestionale_auto.model.Auto;
import com.example.gestionale_auto.repository.AutoRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RiconciliazioneAccontiIvaServiceTest {
    private final RegistrazioneIvaRepository registrations=mock(RegistrazioneIvaRepository.class);
    private final RiconciliazioneAccontoIvaRepository allocations=mock(RiconciliazioneAccontoIvaRepository.class);
    private final RegimeIvaVeicoloRepository regimes=mock(RegimeIvaVeicoloRepository.class);
    private final AutoRepository autos=mock(AutoRepository.class);
    private final RiconciliazioneAccontiIvaService service=new RiconciliazioneAccontiIvaService(
        registrations,allocations,regimes,autos,new ObjectMapper());
    private final List<RiconciliazioneAccontoIva> saved=new ArrayList<>();

    @Test
    void riconciliaAccontiMultipliParzialiSullaStessaFatturaFinale() {
        RegistrazioneIva advance1=registration(1L,"TD02",100L,50,11);
        RegistrazioneIva advance2=registration(2L,"TD03",200L,50,11);
        RegistrazioneIva finalInvoice=registration(3L,"TD01",300L,100,22);
        when(registrations.findByIdWithRighe(1L)).thenReturn(Optional.of(advance1));
        when(registrations.findByIdWithRighe(2L)).thenReturn(Optional.of(advance2));
        when(registrations.findByIdWithRighe(3L)).thenReturn(Optional.of(finalInvoice));
        when(regimes.findByAutoId(77L)).thenReturn(Optional.of(validRegime()));
        when(autos.existsById(77L)).thenReturn(true);
        when(allocations.findByHashOperazione(anyString())).thenReturn(Optional.empty());
        when(allocations.sommaImponibileAcconto(anyLong())).thenAnswer(i->sumSource(i.getArgument(0),true));
        when(allocations.sommaImpostaAcconto(anyLong())).thenAnswer(i->sumSource(i.getArgument(0),false));
        when(allocations.sommaImponibileFinale(300L)).thenAnswer(i->sumFinal(true));
        when(allocations.sommaImpostaFinale(300L)).thenAnswer(i->sumFinal(false));
        when(allocations.save(any())).thenAnswer(i->{RiconciliazioneAccontoIva x=i.getArgument(0);x.setId((long)saved.size()+1);saved.add(x);return x;});

        var first=service.crea(request(1L,100L,3L,300L,30,6));
        var second=service.crea(request(2L,200L,3L,300L,20,4));

        assertEquals(new BigDecimal("30.00"),first.imponibile());
        assertEquals(new BigDecimal("20.00"),second.imponibile());
        assertEquals(2,saved.size());
        assertEquals(new BigDecimal("50.00"),sumFinal(true));
        assertEquals(new BigDecimal("10.00"),sumFinal(false));
    }

    @Test
    void bloccaSovraAllocazioneSullaRigaFinale() {
        RegistrazioneIva advance1=registration(1L,"TD02",100L,70,15.4);
        RegistrazioneIva advance2=registration(2L,"TD02",200L,40,8.8);
        RegistrazioneIva finalInvoice=registration(3L,"TD01",300L,100,22);
        when(registrations.findByIdWithRighe(1L)).thenReturn(Optional.of(advance1));
        when(registrations.findByIdWithRighe(2L)).thenReturn(Optional.of(advance2));
        when(registrations.findByIdWithRighe(3L)).thenReturn(Optional.of(finalInvoice));
        when(regimes.findByAutoId(77L)).thenReturn(Optional.of(validRegime()));
        when(autos.existsById(77L)).thenReturn(true);
        when(allocations.findByHashOperazione(anyString())).thenReturn(Optional.empty());
        when(allocations.sommaImponibileAcconto(anyLong())).thenReturn(BigDecimal.ZERO);
        when(allocations.sommaImpostaAcconto(anyLong())).thenReturn(BigDecimal.ZERO);
        when(allocations.sommaImponibileFinale(300L)).thenAnswer(i->sumFinal(true));
        when(allocations.sommaImpostaFinale(300L)).thenAnswer(i->sumFinal(false));
        when(allocations.save(any())).thenAnswer(i->{RiconciliazioneAccontoIva x=i.getArgument(0);x.setId((long)saved.size()+1);saved.add(x);return x;});
        service.crea(request(1L,100L,3L,300L,70,15.4));

        assertThrows(org.springframework.web.server.ResponseStatusException.class,
            ()->service.crea(request(2L,200L,3L,300L,40,8.8)));
        assertEquals(1,saved.size());
    }

    private BigDecimal sumSource(Long id,boolean taxable){return saved.stream().filter(x->x.getRigaAcconto().getId().equals(id))
        .map(x->taxable?x.getImponibileAllocato():x.getImpostaAllocata()).reduce(BigDecimal.ZERO,BigDecimal::add);}
    private BigDecimal sumFinal(boolean taxable){return saved.stream().filter(x->x.getRigaFinale().getId().equals(300L))
        .map(x->taxable?x.getImponibileAllocato():x.getImpostaAllocata()).reduce(BigDecimal.ZERO,BigDecimal::add);}
    private RiconciliazioneAccontoIvaRequest request(long reg,long row,long finalReg,long finalRow,double taxable,double tax){
        return new RiconciliazioneAccontoIvaRequest(reg,row,finalReg,finalRow,77L,BigDecimal.valueOf(taxable),BigDecimal.valueOf(tax));
    }
    private RegistrazioneIva registration(long id,String type,long rowId,double taxable,double tax){
        DocumentoAmministrativo doc=new DocumentoAmministrativo();doc.setId(id);doc.setTipo(DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO);
        doc.setStato(DocumentoAmministrativo.Stato.REGISTRATO);doc.setDataDocumento(LocalDate.of(2026,1,1));
        doc.setDatiEstratti("{\"revisioneIva\":{\"righe\":[{\"numeroRiga\":1,\"veicoloId\":\"77\"}]}}");
        RegistrazioneIva reg=new RegistrazioneIva();reg.setId(id);reg.setDocumento(doc);reg.setTipoDocumentoXml(type);
        reg.setDirezione(RegistrazioneIva.Direzione.ACQUISTO);reg.setStato(StatoRegistrazioneIva.VALIDATA);
        RigaRegistrazioneIva row=new RigaRegistrazioneIva();row.setId(rowId);row.setRegistrazione(reg);row.setNumeroRiga(1);
        row.setAliquotaIva(new BigDecimal("22.0000"));row.setNatura(null);row.setImponibile(BigDecimal.valueOf(taxable).setScale(2));
        row.setImposta(BigDecimal.valueOf(tax).setScale(2));reg.setRighe(new ArrayList<>(List.of(row)));return reg;
    }
    private RegimeIvaVeicolo validRegime(){RegimeIvaVeicolo x=new RegimeIvaVeicolo();x.setStatoVerifica(StatoVerificaIva.VALIDATO);return x;}
}
