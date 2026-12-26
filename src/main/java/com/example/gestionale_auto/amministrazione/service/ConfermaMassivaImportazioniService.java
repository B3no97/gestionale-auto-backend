package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.*;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.model.ImportazioneDocumentale;
import com.example.gestionale_auto.amministrazione.repository.ImportazioneDocumentaleRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class ConfermaMassivaImportazioniService {
    private final ImportazioneDocumentaleRepository repository;
    private final CodaImportazioniService coda;
    private final ObjectMapper mapper;

    public ImportazioneMassivaRiepilogo riepilogo(List<Long> richiesti) {
        List<Long> ids = richiesti == null || richiesti.isEmpty()
            ? repository.findRecentIds(PageRequest.of(0, 100))
            : richiesti.stream().filter(Objects::nonNull).distinct().limit(100).toList();
        List<ImportazioneMassivaRiepilogo.Elemento> righe = new ArrayList<>();
        Set<String> hashVisti = new HashSet<>();
        int validi=0, bloccati=0, duplicati=0, acquisto=0, vendita=0, daVerificare=0, anomalie=0;
        for (Long id : ids) {
            ImportazioneDocumentale elemento = repository.findById(id).orElse(null);
            if (elemento == null) continue;
            Valutazione v = valuta(elemento);
            boolean duplicato = elemento.getSha256()!=null && (
                !hashVisti.add(elemento.getSha256()) || duplicatoGiaRegistrato(elemento));
            List<String> motivi = new ArrayList<>(v.motivi());
            if (duplicato) motivi.add("Hash duplicato in questa selezione.");
            boolean ok = v.valido() && !duplicato;
            if (ok) validi++; else bloccati++;
            if (duplicato) duplicati++;
            switch(v.direzione()) {
                case "ACQUISTO" -> acquisto++;
                case "VENDITA" -> vendita++;
                case "ANOMALIA" -> anomalie++;
                default -> daVerificare++;
            }
            righe.add(new ImportazioneMassivaRiepilogo.Elemento(elemento.getId(), elemento.getNomeOriginale(),
                v.direzione(), ok ? "VALIDO" : (duplicato ? "DUPLICATO" : v.esito()), ok,
                List.copyOf(motivi), v.avvisi()));
        }
        return new ImportazioneMassivaRiepilogo(righe.size(), validi, bloccati, duplicati,
            acquisto, vendita, daVerificare, anomalie, righe);
    }

    public ImportazioneConfermaMassivaEsito conferma(ImportazioneConfermaMassivaRequest request) {
        if (request == null || request.elementi() == null || request.elementi().isEmpty())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seleziona almeno un elemento.");
        if (request.elementi().size() > 100)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "È possibile elaborare al massimo 100 elementi per richiesta.");

        int registrati=0, giaRegistrati=0, bloccati=0, errori=0;
        List<ImportazioneConfermaMassivaEsito.Elemento> esiti = new ArrayList<>();
        Set<Long> ids = new HashSet<>();
        Set<String> hashVisti = new HashSet<>();
        for (ImportazioneConfermaMassivaItemRequest item : request.elementi()) {
            Long id = item.id();
            if (!ids.add(id)) {
                bloccati++;
                esiti.add(new ImportazioneConfermaMassivaEsito.Elemento(id,"DUPLICATO_NELLA_RICHIESTA",null,"ID ripetuto nella richiesta."));
                continue;
            }
            ImportazioneDocumentale corrente = repository.findById(id).orElse(null);
            if (corrente == null) {
                bloccati++;
                esiti.add(new ImportazioneConfermaMassivaEsito.Elemento(id,"NON_TROVATO",null,"Elemento non presente in coda."));
                continue;
            }
            if (corrente.getStato() == ImportazioneDocumentale.Stato.REGISTRATA && corrente.getDocumentoId()!=null) {
                giaRegistrati++;
                esiti.add(new ImportazioneConfermaMassivaEsito.Elemento(id,"GIA_REGISTRATO",corrente.getDocumentoId(),"Operazione già completata; nessun duplicato creato."));
                continue;
            }
            Valutazione v = valuta(corrente);
            if (corrente.getSha256()!=null && (
                    !hashVisti.add(corrente.getSha256()) || duplicatoGiaRegistrato(corrente))) {
                bloccati++;
                esiti.add(new ImportazioneConfermaMassivaEsito.Elemento(id,"DUPLICATO",null,"Hash già presente tra gli elementi selezionati."));
                continue;
            }
            String direzioneRichiesta = direzione(item.conferma().documento().tipo());
            if (!v.valido() || !direzioneRichiesta.equals(v.direzione())
                    || !datiConfermaCoerenti(corrente, item.conferma().documento())) {
                bloccati++;
                String motivo = !v.valido() ? String.join(" ",v.motivi())
                    : !direzioneRichiesta.equals(v.direzione()) ? "La tipologia confermata non coincide con la direzione riconosciuta."
                    : "Data o importi confermati non coincidono con i dati completi estratti.";
                esiti.add(new ImportazioneConfermaMassivaEsito.Elemento(id,"BLOCCATO",null,motivo));
                continue;
            }
            try {
                DocumentoRequest originale = item.conferma().documento();
                DocumentoRequest senzaControparte = new DocumentoRequest(originale.tipo(), originale.stato(),
                    originale.numeroDocumento(), originale.dataDocumento(), originale.dataScadenza(), null,
                    originale.imponibile(), originale.imposta(), originale.totale(), originale.valuta(), originale.descrizione());
                ImportazioneConfermaRequest richiestaSicura = new ImportazioneConfermaRequest(
                    senzaControparte, item.conferma().datiEstratti());
                DocumentoAmministrativo documento = coda.conferma(id, richiestaSicura);
                registrati++;
                esiti.add(new ImportazioneConfermaMassivaEsito.Elemento(id,"REGISTRATO",documento.getId(),
                    "Documento acquisito; stato dell'automazione contabile verificabile nell'archivio."));
            } catch (Exception e) {
                ImportazioneDocumentale dopoErrore = repository.findById(id).orElse(null);
                if (dopoErrore != null && dopoErrore.getStato() == ImportazioneDocumentale.Stato.REGISTRATA
                        && dopoErrore.getDocumentoId() != null) {
                    giaRegistrati++;
                    esiti.add(new ImportazioneConfermaMassivaEsito.Elemento(id,"GIA_REGISTRATO",
                        dopoErrore.getDocumentoId(),"Operazione già completata; nessun duplicato creato."));
                } else {
                    errori++;
                    log.warn("Conferma massiva importazione fallita: id={}, eccezione={}", id, e.getClass().getSimpleName());
                    esiti.add(new ImportazioneConfermaMassivaEsito.Elemento(id,"ERRORE",null,
                        "Conferma non completata. L'elemento resta da verificare; gli altri elementi proseguono."));
                }
            }
        }
        return new ImportazioneConfermaMassivaEsito(request.elementi().size(),registrati,giaRegistrati,bloccati,errori,esiti);
    }

    private Valutazione valuta(ImportazioneDocumentale elemento) {
        List<String> motivi = new ArrayList<>();
        List<String> avvisi = new ArrayList<>();
        if (elemento.getStato()!=ImportazioneDocumentale.Stato.DA_REVISIONARE)
            motivi.add("Elemento non più in stato Da verificare.");
        if (elemento.getPercorsoStorage()==null) motivi.add("File originale non disponibile.");
        JsonNode root;
        try { root = mapper.readTree(elemento.getAnteprimaJson()==null ? "{}" : elemento.getAnteprimaJson()); }
        catch(Exception e) { return new Valutazione("ANOMALIA","ANOMALIA",false,List.of("Anteprima non leggibile."),List.of()); }
        String tipo = root.path("tipoSuggerito").asText("");
        if (!"FATTURA_ACQUISTO".equals(tipo) && !"FATTURA_VENDITA".equals(tipo))
            motivi.add("Tipologia non supportata dalla conferma massiva: revisione singola necessaria.");
        JsonNode campi=root.path("campiDocumento");
        String suggerita = campi.path("direzioneSuggerita").asText("");
        String direzione;
        if (!suggerita.isBlank()) {
            direzione = "ACQUISTO".equalsIgnoreCase(suggerita) ? "ACQUISTO"
                : "VENDITA".equalsIgnoreCase(suggerita) ? "VENDITA"
                : "ANOMALIA".equalsIgnoreCase(suggerita) ? "ANOMALIA" : "DA_VERIFICARE";
        } else {
            direzione = tipo.contains("ACQUISTO") ? "ACQUISTO"
                : tipo.contains("VENDITA") ? "VENDITA" : "DA_VERIFICARE";
        }
        JsonNode riepiloghi=root.path("riepiloghiIva");
        boolean imponibileCompleto=sommaIva(riepiloghi,"imponibile");
        boolean impostaCompleta=sommaIva(riepiloghi,"imposta");
        if (!numero(campi,"importoTotaleDocumento") || !imponibileCompleto || !impostaCompleta)
            motivi.add("Totale documento, imponibile o IVA mancanti/non numerici.");
        if (campi.path("data").asText("").isBlank()) motivi.add("Data documento mancante.");
        if (direzione.equals("DA_VERIFICARE") || direzione.equals("ANOMALIA"))
            motivi.add("Direzione non riconosciuta con sufficiente certezza.");
        JsonNode warning=root.path("avvisi");
        if(warning.isArray()) warning.forEach(x -> avvisi.add(x.asText()));
        boolean valido=motivi.isEmpty() && (direzione.equals("ACQUISTO")||direzione.equals("VENDITA"));
        return new Valutazione(direzione,valido?"VALIDO":"BLOCCATO",valido,motivi,avvisi);
    }

    private boolean duplicatoGiaRegistrato(ImportazioneDocumentale elemento) {
        if (elemento.getSha256() == null) return false;
        return repository.findAllBySha256(elemento.getSha256()).stream()
            .anyMatch(altro -> !altro.getId().equals(elemento.getId())
                && altro.getStato() == ImportazioneDocumentale.Stato.REGISTRATA);
    }

    private boolean sommaIva(JsonNode righe,String campo) {
        if (!righe.isArray() || righe.isEmpty()) return false;
        for (JsonNode riga : righe) {
            String valore=riga.path(campo).asText("");
            if (valore.isBlank()) return false;
            try { new BigDecimal(valore); } catch(Exception e) { return false; }
        }
        return true;
    }
    private boolean numero(JsonNode node,String campo) {
        String s=node.path(campo).asText("");
        if(s.isBlank()) return false;
        try { new BigDecimal(s); return true; } catch(Exception e) { return false; }
    }
    private boolean datiConfermaCoerenti(ImportazioneDocumentale elemento, DocumentoRequest d) {
        if (d == null || d.dataDocumento()==null || d.imponibile()==null || d.imposta()==null || d.totale()==null) return false;
        try {
            JsonNode root=mapper.readTree(elemento.getAnteprimaJson());
            JsonNode campi=root.path("campiDocumento");
            java.time.LocalDate dataEstratta=java.time.LocalDate.parse(campi.path("data").asText());
            BigDecimal totaleEstratto=new BigDecimal(campi.path("importoTotaleDocumento").asText());
            BigDecimal imponibileEstratto=sommaIvaValore(root.path("riepiloghiIva"),"imponibile");
            BigDecimal impostaEstratta=sommaIvaValore(root.path("riepiloghiIva"),"imposta");
            return dataEstratta.equals(d.dataDocumento())
                && totaleEstratto.compareTo(d.totale())==0
                && imponibileEstratto.compareTo(d.imponibile())==0
                && impostaEstratta.compareTo(d.imposta())==0;
        } catch(Exception e) {
            return false;
        }
    }

    private BigDecimal sommaIvaValore(JsonNode righe,String campo) {
        if (!righe.isArray() || righe.isEmpty()) throw new IllegalArgumentException("Riepilogo IVA incompleto");
        BigDecimal totale=BigDecimal.ZERO;
        for(JsonNode riga:righe) totale=totale.add(new BigDecimal(riga.path(campo).asText()));
        return totale;
    }
    private String direzione(DocumentoAmministrativo.Tipo tipo) {
        if(tipo==DocumentoAmministrativo.Tipo.FATTURA_ACQUISTO || tipo==DocumentoAmministrativo.Tipo.ATTO_ACQUISTO) return "ACQUISTO";
        if(tipo==DocumentoAmministrativo.Tipo.FATTURA_VENDITA || tipo==DocumentoAmministrativo.Tipo.ATTO_VENDITA) return "VENDITA";
        return "DA_VERIFICARE";
    }
    private record Valutazione(String direzione,String esito,boolean valido,List<String> motivi,List<String> avvisi) {}
}
