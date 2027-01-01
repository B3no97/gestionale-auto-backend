package com.example.gestionale_auto.amministrazione.dto;
import java.time.Instant;
public record ImportazioneZipBatchVoceResponse(Long id,String percorsoEntry,String nomeOriginale,String sha256Entry,String stato,Long importazioneId,String errore,int tentativi,Instant modificataIl) {}
