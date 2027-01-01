package com.example.gestionale_auto.amministrazione.dto;
import java.time.Instant; import java.util.List;
public record OrphanScanResponse(Long id,Instant creataIl,int oggettiScansionati,int riferimentiDb,int candidatiOrfani,List<String> percorsiCandidati,boolean cancellazioniEseguite) {}