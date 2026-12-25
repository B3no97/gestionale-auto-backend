package com.example.gestionale_auto.amministrazione.dto;

import java.util.List;
import java.util.Map;

/**
 * Anteprima non persistita: i valori devono essere verificati dall'utente prima della conferma.
 */
public record ImportazionePreview(
    String formato,
    String metodoEstrazione,
    String tipoSuggerito,
    Map<String, Object> campiDocumento,
    Map<String, Object> cedentePrestatore,
    Map<String, Object> cessionarioCommittente,
    List<Map<String, Object>> righe,
    List<Map<String, Object>> riepiloghiIva,
    List<Map<String, Object>> pagamenti,
    Map<String, Object> veicolo,
    String testoEstratto,
    List<String> avvisi
) {}
