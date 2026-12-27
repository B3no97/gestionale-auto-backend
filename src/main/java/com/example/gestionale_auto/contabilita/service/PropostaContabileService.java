package com.example.gestionale_auto.contabilita.service;

import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.contabilita.dto.PrimaNotaResponse;
import com.example.gestionale_auto.contabilita.dto.PropostaContabileAutomaticaResponse;
import com.example.gestionale_auto.contabilita.model.*;
import com.example.gestionale_auto.contabilita.repository.CausaleContabileRepository;
import com.example.gestionale_auto.contabilita.repository.PeriodoContabileRepository;
import com.example.gestionale_auto.contabilita.repository.PrimaNotaRepository;
import com.example.gestionale_auto.exception.NotFoundException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PropostaContabileService {
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final DocumentoAmministrativoRepository documenti;
    private final CausaleContabileRepository causali;
    private final PrimaNotaRepository primaNota;
    private final PeriodoContabileRepository periodi;
    private final ObjectMapper objectMapper;
    private final ContabilitaService contabilita;


    /**
     * Simula la generazione della bozza senza salvare alcuna entità o modificare lo stato contabile.
     * Riutilizza gli stessi controlli e le stesse fonti importo della generazione effettiva.
     */
    @Transactional(readOnly = true)
    public SimulazionePropostaContabile simulaBozza(Long documentoId, Long causaleId) {
        List<String> blocchi = new ArrayList<>();
        BigDecimal dare = ZERO;
        BigDecimal avere = ZERO;
        int righe = 0;
        try {
            DocumentoAmministrativo documento = documenti.findById(documentoId)
                .orElseThrow(() -> new NotFoundException("Documento amministrativo non trovato."));
            CausaleContabile causale = causali.findById(causaleId)
                .orElseThrow(() -> new NotFoundException("Causale contabile non trovata."));
            if (documento.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO)
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Documento archiviato.");
            if (!causale.isAttiva())
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Causale disattivata.");
            if (causale.getTipoDocumento() != documento.getTipo())
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Tipo documento incompatibile con la causale.");
            LocalDate data = documento.getDataDocumento();
            PeriodoContabile periodo = periodi.findFirstByDataInizioLessThanEqualAndDataFineGreaterThanEqual(data, data)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Non esiste un periodo contabile che includa la data del documento."));
            if (periodo.getStato() != StatoPeriodoContabile.APERTO)
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Il documento ricade in un periodo contabile chiuso.");
            JsonNode snapshot = leggiSnapshot(documento);
            verificaDirezioneConfermata(snapshot);
            for (RigaCausaleContabile regola : causale.getRighe()) {
                ContoContabile conto = regola.getConto();
                if (!conto.isAttivo() || !conto.isMovimentabile())
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Conto " + conto.getCodice() + " non attivo o non movimentabile.");
                anagraficaPerRiga(documento, regola);
                for (ImportoProposto importo : risolviImporti(regola.getFonteImporto(), documento, snapshot)) {
                    BigDecimal valore = normalizzaImporto(importo.valore(), regola.getFonteImporto());
                    if (valore.signum() == 0) continue;
                    righe++;
                    if (regola.getVerso() == VersoContabile.DARE) dare = dare.add(valore);
                    else avere = avere.add(valore);
                }
            }
            if (righe < 2)
                blocchi.add("La causale non produce almeno due righe con importo positivo.");
            if (dare.compareTo(avere) != 0)
                blocchi.add("Quadratura non rispettata: Dare " + dare.toPlainString() + " / Avere " + avere.toPlainString() + ".");
        } catch (ResponseStatusException ex) {
            blocchi.add(ex.getReason() == null ? ex.getMessage() : ex.getReason());
        }
        boolean quadrata = blocchi.isEmpty() && righe >= 2 && dare.compareTo(avere) == 0;
        return new SimulazionePropostaContabile(quadrata, righe, dare, avere, blocchi);
    }

    public record SimulazionePropostaContabile(
        boolean quadrata, int righe, BigDecimal dare, BigDecimal avere, List<String> blocchi
    ) {}

    /**
     * Crea esclusivamente una BOZZA. La contabilizzazione definitiva resta un'azione esplicita.
     * Il lock sul documento e la chiave univoca di idempotenza proteggono dalle richieste concorrenti.
     */
    @Transactional
    public PrimaNotaResponse generaBozza(Long documentoId, Long causaleId) {
        DocumentoAmministrativo documento = documenti.findByIdForUpdate(documentoId)
            .orElseThrow(() -> new NotFoundException("Documento amministrativo non trovato: " + documentoId));
        if (documento.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Documento archiviato: ripristinarlo prima di generare una proposta contabile.");
        }
        CausaleContabile causale = causali.findById(causaleId)
            .orElseThrow(() -> new NotFoundException("Causale contabile non trovata: " + causaleId));

        if (!causale.isAttiva()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La causale contabile è disattivata.");
        }
        if (causale.getTipoDocumento() != documento.getTipo()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "La causale selezionata non è compatibile con il tipo del documento.");
        }

        String chiave = "DOCUMENTO:" + documentoId + ":CAUSALE:" + causaleId;
        var perChiave = primaNota.findByChiaveIdempotenza(chiave);
        if (perChiave.isPresent()) {
            PrimaNota esistente = perChiave.get();
            if (esistente.getStato() == StatoPrimaNota.BOZZA) {
                return contabilita.dettaglioPrimaNota(esistente.getId());
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Esiste già una registrazione derivata da questa causale per il documento. Non viene generata una seconda scrittura.");
        }

        var collegata = primaNota.findFirstByDocumentoIdAndStornoDiIsNullOrderByIdDesc(documentoId);
        if (collegata.isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Il documento è già collegato a una scrittura di prima nota. Verificare lo storico prima di generare un'altra proposta.");
        }

        LocalDate data = documento.getDataDocumento();
        PeriodoContabile periodo = periodi.findFirstByDataInizioLessThanEqualAndDataFineGreaterThanEqual(data, data)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Non esiste un periodo contabile che includa la data del documento."));
        if (periodo.getStato() != StatoPeriodoContabile.APERTO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Il documento ricade in un periodo contabile chiuso: la proposta non può essere generata.");
        }

        JsonNode snapshot = leggiSnapshot(documento);
        verificaDirezioneConfermata(snapshot);
        PrimaNota proposta = new PrimaNota();
        proposta.setDataRegistrazione(data);
        proposta.setDescrizione(descrizioneProposta(documento, causale));
        proposta.setDocumento(documento);
        proposta.setOrigine(OriginePrimaNota.DOCUMENTO);
        proposta.setRiferimentoOrigine(("Causale " + causale.getCodice() + " v" + causale.getVersione()));
        proposta.setChiaveIdempotenza(chiave);
        proposta.setStato(StatoPrimaNota.BOZZA);
        proposta.setUtenteCreazione(utenteCorrente());

        BigDecimal totaleDare = ZERO;
        BigDecimal totaleAvere = ZERO;
        int numeroRiga = 0;
        for (RigaCausaleContabile regola : causale.getRighe()) {
            ContoContabile conto = regola.getConto();
            if (!conto.isAttivo() || !conto.isMovimentabile()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La causale contiene il conto " + conto.getCodice() + " non più attivo o non movimentabile.");
            }
            AnagraficaAmministrativa anagrafica = anagraficaPerRiga(documento, regola);
            List<ImportoProposto> importi = risolviImporti(regola.getFonteImporto(), documento, snapshot);
            for (ImportoProposto importo : importi) {
                BigDecimal valore = normalizzaImporto(importo.valore(), regola.getFonteImporto());
                if (valore.signum() == 0) continue;

                RigaPrimaNota riga = new RigaPrimaNota();
                riga.setNumeroRiga(++numeroRiga);
                riga.setConto(conto);
                riga.setContoCodiceSnapshot(conto.getCodice());
                riga.setContoDescrizioneSnapshot(conto.getDescrizione());
                riga.setAnagrafica(anagrafica);
                riga.setDescrizione(limita(regola.getDescrizione() + importo.dettaglio(), 300));
                riga.setDare(regola.getVerso() == VersoContabile.DARE ? valore : ZERO);
                riga.setAvere(regola.getVerso() == VersoContabile.AVERE ? valore : ZERO);
                proposta.aggiungiRiga(riga);

                if (regola.getVerso() == VersoContabile.DARE) totaleDare = totaleDare.add(valore);
                else totaleAvere = totaleAvere.add(valore);
            }
        }

        if (proposta.getRighe().size() < 2) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "La causale non ha prodotto almeno due righe con importo positivo. Verificare le fonti importo e i dati del documento.");
        }
        if (totaleDare.compareTo(totaleAvere) != 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "La proposta non è quadrata: Dare " + totaleDare.toPlainString()
                    + " EUR, Avere " + totaleAvere.toPlainString()
                    + " EUR. Nessuna scrittura è stata salvata; correggere la causale o verificare gli importi del documento.");
        }

        PrimaNota salvata = primaNota.save(proposta);
        return contabilita.dettaglioPrimaNota(salvata.getId());
    }

    /**
     * Seleziona autonomamente la causale in base a tipo documento e controparte.
     * Una causale specifica per controparte ha precedenza su una causale generica.
     * Le ambiguità non vengono risolte arbitrariamente.
     */
    @Transactional
    public PropostaContabileAutomaticaResponse generaBozzaAutomatica(Long documentoId) {
        DocumentoAmministrativo documento = documenti.findByIdForUpdate(documentoId)
            .orElseThrow(() -> new NotFoundException("Documento amministrativo non trovato: " + documentoId));
        if (documento.getStato() == DocumentoAmministrativo.Stato.ARCHIVIATO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Documento archiviato: l'automazione contabile è disabilitata.");
        }
        verificaDirezioneConfermata(leggiSnapshot(documento));
        List<CausaleContabile> candidati = causali
            .findAllByTipoDocumentoAndAttivaTrueOrderByIdAsc(documento.getTipo());

        if (candidati.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Non esiste ancora una causale attiva per il tipo di documento. Configurare una regola una sola volta: VECTO la riutilizzerà per i documenti successivi.");
        }

        Long anagraficaDocumentoId = documento.getAnagrafica() == null
            ? null : documento.getAnagrafica().getId();
        List<CausaleContabile> specifiche = anagraficaDocumentoId == null ? List.of()
            : candidati.stream()
                .filter(c -> c.getAnagrafica() != null
                    && anagraficaDocumentoId.equals(c.getAnagrafica().getId()))
                .toList();

        CausaleContabile selezionata;
        BigDecimal confidenza;
        String motivazione;
        if (specifiche.size() == 1) {
            selezionata = specifiche.get(0);
            confidenza = new BigDecimal("100.00");
            motivazione = "Corrispondenza esatta per tipo documento e controparte già associata a una causale specifica.";
        } else if (specifiche.size() > 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Sono presenti più causali attive per la stessa controparte e tipologia documento. Disattivare o unificare le regole duplicate.");
        } else {
            List<CausaleContabile> generiche = candidati.stream()
                .filter(c -> c.getAnagrafica() == null)
                .toList();
            if (generiche.size() == 1) {
                selezionata = generiche.get(0);
                confidenza = new BigDecimal("85.00");
                motivazione = "Corrispondenza per tipologia documento tramite causale generica; la controparte non ha una regola specifica.";
            } else if (generiche.size() > 1) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Sono presenti più causali generiche attive per questo tipo di documento. VECTO non sceglie arbitrariamente tra regole concorrenti.");
            } else {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Nessuna causale automatica corrisponde al documento. Serve configurare una regola per questa controparte o una causale generica.");
            }
        }

        PrimaNotaResponse proposta = generaBozza(documentoId, selezionata.getId());
        return new PropostaContabileAutomaticaResponse(
            selezionata.getId(), selezionata.getCodice(), selezionata.getVersione(),
            confidenza, motivazione, proposta, selezionata.isAutocontabilizza());
    }

    private AnagraficaAmministrativa anagraficaPerRiga(
            DocumentoAmministrativo documento, RigaCausaleContabile regola) {
        ContoContabile conto = regola.getConto();
        TipoPartitarioConto tipo = conto.getTipoPartitario();
        if (tipo == TipoPartitarioConto.NESSUNO) {
            if (regola.isAssociaAnagraficaDocumento()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La causale richiede una controparte su un conto non configurato per il partitario.");
            }
            return null;
        }
        if (!regola.isAssociaAnagraficaDocumento()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "La riga " + regola.getNumeroRiga() + " deve associare la controparte al conto di partitario.");
        }
        AnagraficaAmministrativa anagrafica = documento.getAnagrafica();
        if (anagrafica == null) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Il documento non è collegato a un'anagrafica, necessaria per il conto " + conto.getCodice() + ".");
        }
        boolean compatibile = tipo == TipoPartitarioConto.CLIENTE
            ? anagrafica.getRuolo() == AnagraficaAmministrativa.Ruolo.CLIENTE
                || anagrafica.getRuolo() == AnagraficaAmministrativa.Ruolo.ENTRAMBI
            : anagrafica.getRuolo() == AnagraficaAmministrativa.Ruolo.FORNITORE
                || anagrafica.getRuolo() == AnagraficaAmministrativa.Ruolo.ENTRAMBI;
        if (!compatibile) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Il ruolo dell'anagrafica non è compatibile con il conto " + conto.getCodice() + ".");
        }
        return anagrafica;
    }

    private JsonNode leggiSnapshot(DocumentoAmministrativo documento) {
        if (documento.getDatiEstratti() == null || documento.getDatiEstratti().isBlank()) return objectMapper.createObjectNode();
        try {
            JsonNode root = objectMapper.readTree(documento.getDatiEstratti());
            if (root == null || !root.isObject()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "I dati estratti del documento non hanno una struttura JSON valida.");
            }
            return root;
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "I dati estratti del documento non sono leggibili: non è possibile generare la proposta contabile.");
        }
    }

    /**
     * I documenti importati possono generare proposte solo dopo una conferma esplicita
     * della direzione. La verifica è ripetuta nel backend anche per le chiamate dirette.
     * I documenti creati manualmente senza metadati di importazione mantengono il flusso attuale.
     */
    private void verificaDirezioneConfermata(JsonNode snapshot) {
        boolean importato = snapshot.has("formato")
            || snapshot.has("direzioneSuggerita")
            || snapshot.has("direzioneConfermata");
        if (!importato) return;
        String direzione = testo(snapshot.path("direzioneConfermata"));
        if (!"ACQUISTO".equals(direzione) && !"VENDITA".equals(direzione)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Direzione del documento non confermata o anomala. Selezionare Acquisto o Vendita e verificare la controparte prima di generare la proposta contabile.");
        }
    }

    private List<ImportoProposto> risolviImporti(
            FonteImportoContabile fonte, DocumentoAmministrativo documento, JsonNode snapshot) {
        JsonNode campi = snapshot.path("campiDocumento");
        JsonNode riepiloghi = snapshot.path("riepiloghiIva");
        return switch (fonte) {
            case TOTALE_DOCUMENTO -> singolo(primoNonNullo(documento.getTotale(),
                decimale(campi.path("importoTotaleDocumento"))), "totale documento");
            case TOTALE_DOCUMENTO_MENO_RITENUTE -> {
                BigDecimal totale = primoNonNullo(documento.getTotale(),
                    decimale(campi.path("importoTotaleDocumento")));
                if (totale == null) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Il documento non contiene il totale necessario per calcolare il netto ritenute.");
                }
                BigDecimal ritenute = decimale(campi.path("ritenute"));
                if (ritenute == null && campi.path("ritenutePresenti").asBoolean(false)) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Il documento contiene dati di ritenuta ma il relativo importo manca o non è valido.");
                }
                BigDecimal netto = totale.subtract(ritenute == null ? ZERO : ritenute);
                if (netto.signum() < 0) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Le ritenute superano il totale documento: verificare gli importi estratti.");
                }
                yield singolo(netto, "totale documento al netto delle ritenute");
            }
            case IMPONIBILE_DOCUMENTO -> singolo(primoNonNullo(documento.getImponibile(),
                sommaRiepiloghi(riepiloghi, "imponibile")), "imponibile documento");
            case IMPOSTA_DOCUMENTO -> singolo(primoNonNullo(documento.getImposta(),
                sommaRiepiloghi(riepiloghi, "imposta")), "imposta documento");
            case RITENUTA_DOCUMENTO -> singolo(decimale(campi.path("ritenute")), "ritenute");
            case IMPORTO_ATTO -> singolo(primoNonNullo(decimale(campi.path("prezzo")), documento.getTotale()),
                "prezzo/importo dell'atto");
            case RIEPILOGO_IVA_IMPONIBILE -> importiRiepiloghi(riepiloghi, "imponibile");
            case RIEPILOGO_IVA_IMPOSTA -> importiRiepiloghi(riepiloghi, "imposta");
        };
    }

    private List<ImportoProposto> singolo(BigDecimal valore, String descrizione) {
        if (valore == null) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Il documento non contiene l'importo necessario per la fonte: " + descrizione + ".");
        }
        return List.of(new ImportoProposto(valore, ""));
    }

    private List<ImportoProposto> importiRiepiloghi(JsonNode riepiloghi, String campo) {
        if (!riepiloghi.isArray() || riepiloghi.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Il documento non contiene i riepiloghi IVA necessari per la causale.");
        }
        List<ImportoProposto> importi = new ArrayList<>();
        for (JsonNode riepilogo : riepiloghi) {
            BigDecimal valore = decimale(riepilogo.path(campo));
            if (valore == null) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Un riepilogo IVA non contiene il campo " + campo + ".");
            }
            String aliquota = testo(riepilogo.path("aliquotaIva"));
            String natura = testo(riepilogo.path("natura"));
            String dettaglio = aliquota != null ? " (aliquota " + aliquota + "%)"
                : natura != null ? " (natura " + natura + ")" : "";
            importi.add(new ImportoProposto(valore, dettaglio));
        }
        return importi;
    }

    private BigDecimal sommaRiepiloghi(JsonNode riepiloghi, String campo) {
        if (!riepiloghi.isArray() || riepiloghi.isEmpty()) return null;
        BigDecimal somma = ZERO;
        for (JsonNode riepilogo : riepiloghi) {
            BigDecimal valore = decimale(riepilogo.path(campo));
            if (valore == null) return null;
            somma = somma.add(valore);
        }
        return somma;
    }

    private BigDecimal primoNonNullo(BigDecimal primo, BigDecimal secondo) {
        return primo != null ? primo : secondo;
    }

    private BigDecimal decimale(JsonNode nodo) {
        if (nodo == null || nodo.isMissingNode() || nodo.isNull()) return null;
        String valore = nodo.asText();
        if (valore == null || valore.isBlank()) return null;
        try {
            return new BigDecimal(valore.trim());
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Il documento contiene un importo non numerico: " + valore + ".");
        }
    }

    private BigDecimal normalizzaImporto(BigDecimal valore, FonteImportoContabile fonte) {
        if (valore == null || valore.signum() < 0) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "La fonte " + fonte + " contiene un importo mancante o negativo.");
        }
        try {
            return valore.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "La fonte " + fonte + " contiene più di due decimali: l'importo non viene arrotondato automaticamente.");
        }
    }

    private String descrizioneProposta(DocumentoAmministrativo documento, CausaleContabile causale) {
        String riferimento = documento.getNumeroDocumento() == null
            ? "documento #" + documento.getId()
            : "documento " + documento.getNumeroDocumento();
        return limita("Bozza da " + riferimento + " - " + causale.getDescrizione(), 500);
    }

    private String utenteCorrente() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String nome = authentication == null ? null : authentication.getName();
        return nome == null || nome.isBlank() ? "utente-non-identificato"
            : nome.substring(0, Math.min(nome.length(), 150));
    }

    private String testo(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) return null;
        String value = node.asText();
        return value == null || value.isBlank() ? null : value;
    }

    private String limita(String testo, int max) {
        return testo.length() <= max ? testo : testo.substring(0, max);
    }

    private record ImportoProposto(BigDecimal valore, String dettaglio) {}
}
