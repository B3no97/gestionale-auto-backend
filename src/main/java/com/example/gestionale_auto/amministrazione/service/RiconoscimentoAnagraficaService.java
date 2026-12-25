package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.DocumentoRequest;
import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.AnagraficaAmministrativaRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class RiconoscimentoAnagraficaService {
    private final AnagraficaAmministrativaRepository anagrafiche;
    private final ObjectMapper objectMapper;

    @Transactional
    public EsitoRiconoscimento riconosci(DocumentoRequest documento, String datiEstratti) {
        if (documento.anagraficaId() != null) {
            AnagraficaAmministrativa scelta = anagrafiche.findById(documento.anagraficaId()).orElse(null);
            return new EsitoRiconoscimento(scelta, "SELEZIONATA_MANUALMENTE",
                scelta == null ? "Anagrafica indicata non trovata." : "Controparte selezionata esplicitamente dall'operatore.");
        }

        JsonNode root = leggi(datiEstratti);
        if (root == null) {
            return new EsitoRiconoscimento(null, "DA_VERIFICARE",
                "I dati strutturati del documento non sono disponibili: controparte non riconosciuta.");
        }

        String direzioneConfermata = root.path("direzioneConfermata").asText(null);
        String direzioneSuggerita = root.path("campiDocumento").path("direzioneSuggerita").asText(null);
        Direzione direzione = direzione(documento.tipo(),
            direzioneConfermata == null || direzioneConfermata.isBlank() ? direzioneSuggerita : direzioneConfermata);
        if (direzione == Direzione.NON_DETERMINATA) {
            return new EsitoRiconoscimento(null, "DA_VERIFICARE",
                "La direzione acquisto/vendita non è determinabile con certezza: non viene associata una controparte.");
        }

        JsonNode soggetto = direzione == Direzione.ACQUISTO
            ? root.path("cedentePrestatore") : root.path("cessionarioCommittente");
        JsonNode veicolo = root.path("veicolo");
        String partitaIva = normalizzaPartitaIva(testo(soggetto, "partitaIva"), testo(soggetto, "idPaese"));
        String codiceFiscale = normalizzaCodiceFiscale(testo(soggetto, "codiceFiscale"));
        if (partitaIva == null && direzione == Direzione.ACQUISTO) {
            partitaIva = normalizzaPartitaIva(testo(veicolo, "partitaIva"), "IT");
        }
        if (codiceFiscale == null && direzione == Direzione.ACQUISTO) {
            codiceFiscale = normalizzaCodiceFiscale(testo(veicolo, "codiceFiscaleVenditore"));
        }

        String denominazione = denominazione(soggetto);
        if (denominazione == null && direzione == Direzione.ACQUISTO) {
            denominazione = testo(soggetto, "denominazione");
        }
        String identificativoFiscale = partitaIva != null ? partitaIva : codiceFiscale;
        if (identificativoFiscale == null || denominazione == null) {
            return new EsitoRiconoscimento(null, "DA_VERIFICARE",
                "Il documento non contiene sia una denominazione sia una partita IVA/codice fiscale affidabile. La creazione automatica dell'anagrafica è stata evitata.");
        }

        List<AnagraficaAmministrativa> archivio = anagrafiche.findAllByOrderByDenominazioneAsc();
        Set<Long> corrispondenze = new LinkedHashSet<>();
        final String partitaIvaDaConfrontare = partitaIva;
        final String codiceFiscaleDaConfrontare = codiceFiscale;
        List<AnagraficaAmministrativa> perPartitaIva = partitaIvaDaConfrontare == null ? List.of()
            : archivio.stream().filter(a -> partitaIvaDaConfrontare.equals(normalizzaPartitaIva(a.getPartitaIva(), "IT"))).toList();
        List<AnagraficaAmministrativa> perCodiceFiscale = codiceFiscaleDaConfrontare == null ? List.of()
            : archivio.stream().filter(a -> codiceFiscaleDaConfrontare.equals(normalizzaCodiceFiscale(a.getCodiceFiscale()))).toList();
        perPartitaIva.forEach(a -> corrispondenze.add(a.getId()));
        perCodiceFiscale.forEach(a -> corrispondenze.add(a.getId()));

        if (perPartitaIva.size() > 1 || perCodiceFiscale.size() > 1 || corrispondenze.size() > 1) {
            return new EsitoRiconoscimento(null, "CONFLITTO",
                "Gli identificativi fiscali del documento corrispondono a più anagrafiche o a soggetti diversi. È necessaria una verifica.");
        }

        AnagraficaAmministrativa esistente = perPartitaIva.isEmpty()
            ? (perCodiceFiscale.isEmpty() ? null : perCodiceFiscale.get(0))
            : perPartitaIva.get(0);
        if (esistente != null) {
            String partitaIvaEsistente = normalizzaPartitaIva(esistente.getPartitaIva(), "IT");
            String codiceFiscaleEsistente = normalizzaCodiceFiscale(esistente.getCodiceFiscale());
            if ((partitaIva != null && partitaIvaEsistente != null && !partitaIva.equals(partitaIvaEsistente))
                    || (codiceFiscale != null && codiceFiscaleEsistente != null
                        && !codiceFiscale.equals(codiceFiscaleEsistente))) {
                return new EsitoRiconoscimento(null, "CONFLITTO",
                    "Un identificativo fiscale coincide con un'anagrafica, ma l'altro identificativo presente nel documento è diverso. Nessuna associazione automatica eseguita.");
            }
            aggiornaDatiMancanti(esistente, soggetto, partitaIva, codiceFiscale, direzione);
            return new EsitoRiconoscimento(anagrafiche.save(esistente), "ASSOCIATA_ESISTENTE",
                "Controparte riconosciuta tramite identificativo fiscale esatto.");
        }

        AnagraficaAmministrativa nuova = new AnagraficaAmministrativa();
        nuova.setDenominazione(denominazione.length() > 160 ? denominazione.substring(0, 160) : denominazione);
        nuova.setRuolo(direzione == Direzione.ACQUISTO
            ? AnagraficaAmministrativa.Ruolo.FORNITORE : AnagraficaAmministrativa.Ruolo.CLIENTE);
        nuova.setPartitaIva(partitaIva);
        nuova.setCodiceFiscale(codiceFiscale);
        nuova.setIndirizzo(limita(testo(soggetto, "indirizzo"), 200));
        nuova.setComune(limita(testo(soggetto, "comune"), 100));
        nuova.setCap(limita(testo(soggetto, "cap"), 10));
        nuova.setProvincia(limita(testo(soggetto, "provincia"), 2));
        nuova.setEmail(limita(testo(soggetto, "email"), 160));
        nuova.setTelefono(limita(testo(soggetto, "telefono"), 30));
        nuova.setPec(limita(testo(soggetto, "pec"), 160));
        nuova.setCodiceSdi(limita(testo(soggetto, "codiceSdi"), 7));
        nuova.setNote("Anagrafica creata automaticamente da importazione documentale. Identificativo fiscale: "
            + identificativoFiscale + ". Verificare i dati descrittivi sul documento originale.");
        return new EsitoRiconoscimento(anagrafiche.save(nuova), "CREATA_AUTOMATICAMENTE",
            "Nuova anagrafica creata usando la denominazione e l'identificativo fiscale presenti nel documento.");
    }

    public String aggiungiEsitoAlSnapshot(String datiEstratti, EsitoRiconoscimento esito) {
        if (datiEstratti == null || datiEstratti.isBlank()) return datiEstratti;
        try {
            JsonNode parsed = objectMapper.readTree(datiEstratti);
            if (!(parsed instanceof ObjectNode root)) return datiEstratti;
            ObjectNode risultato = objectMapper.createObjectNode();
            risultato.put("stato", esito.stato());
            risultato.put("motivazione", esito.motivazione());
            if (esito.anagrafica() != null) {
                risultato.put("anagraficaId", esito.anagrafica().getId());
                risultato.put("denominazione", esito.anagrafica().getDenominazione());
            }
            root.set("riconoscimentoAnagrafica", risultato);
            return objectMapper.writeValueAsString(root);
        } catch (Exception e) {
            return datiEstratti;
        }
    }

    private JsonNode leggi(String datiEstratti) {
        if (datiEstratti == null || datiEstratti.isBlank()) return null;
        try {
            JsonNode root = objectMapper.readTree(datiEstratti);
            return root != null && root.isObject() ? root : null;
        } catch (Exception e) {
            return null;
        }
    }

    private Direzione direzione(DocumentoAmministrativo.Tipo tipo, String suggerita) {
        if ("ACQUISTO".equalsIgnoreCase(suggerita)) return Direzione.ACQUISTO;
        if ("VENDITA".equalsIgnoreCase(suggerita)) return Direzione.VENDITA;
        return switch (tipo) {
            case FATTURA_ACQUISTO, ATTO_ACQUISTO, SPESE, RICEVUTA -> Direzione.ACQUISTO;
            case FATTURA_VENDITA, ATTO_VENDITA -> Direzione.VENDITA;
            default -> Direzione.NON_DETERMINATA;
        };
    }

    private String denominazione(JsonNode soggetto) {
        String valore = testo(soggetto, "denominazione");
        if (valore != null) return valore.trim();
        String nome = testo(soggetto, "nome");
        String cognome = testo(soggetto, "cognome");
        String persona = ((nome == null ? "" : nome) + " " + (cognome == null ? "" : cognome)).trim();
        return persona.isBlank() ? null : persona;
    }

    private String normalizzaPartitaIva(String valore, String paese) {
        String normalizzato = normalizzaIdentificativo(valore);
        if (normalizzato == null) return null;
        if (paese != null && !paese.isBlank() && !"IT".equalsIgnoreCase(paese.trim())) return null;
        return normalizzato.matches("\\d{11}") ? normalizzato : null;
    }

    private String normalizzaIdentificativo(String valore) {
        if (valore == null || valore.isBlank()) return null;
        String normalizzato = valore.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        return normalizzato.isBlank() ? null : normalizzato;
    }

    private String normalizzaCodiceFiscale(String valore) {
        String normalizzato = normalizzaIdentificativo(valore);
        return normalizzato != null && (normalizzato.matches("[A-Z0-9]{11}") || normalizzato.matches("[A-Z0-9]{16}"))
            ? normalizzato : null;
    }

    private String testo(JsonNode node, String campo) {
        JsonNode valore = node == null ? null : node.get(campo);
        if (valore == null || valore.isNull() || valore.isMissingNode()) return null;
        String testo = valore.asText();
        return testo == null || testo.isBlank() ? null : testo.trim();
    }

    private void aggiornaDatiMancanti(AnagraficaAmministrativa entity, JsonNode soggetto,
                                      String partitaIva, String codiceFiscale, Direzione direzione) {
        if (entity.getPartitaIva() == null || entity.getPartitaIva().isBlank()) entity.setPartitaIva(partitaIva);
        if (entity.getCodiceFiscale() == null || entity.getCodiceFiscale().isBlank()) entity.setCodiceFiscale(codiceFiscale);
        if (vuoto(entity.getIndirizzo())) entity.setIndirizzo(limita(testo(soggetto, "indirizzo"), 200));
        if (vuoto(entity.getComune())) entity.setComune(limita(testo(soggetto, "comune"), 100));
        if (vuoto(entity.getCap())) entity.setCap(limita(testo(soggetto, "cap"), 10));
        if (vuoto(entity.getProvincia())) entity.setProvincia(limita(testo(soggetto, "provincia"), 2));
        if (vuoto(entity.getEmail())) entity.setEmail(limita(testo(soggetto, "email"), 160));
        if (vuoto(entity.getTelefono())) entity.setTelefono(limita(testo(soggetto, "telefono"), 30));
        if (vuoto(entity.getPec())) entity.setPec(limita(testo(soggetto, "pec"), 160));
        if (vuoto(entity.getCodiceSdi())) entity.setCodiceSdi(limita(testo(soggetto, "codiceSdi"), 7));

        if (entity.getRuolo() == AnagraficaAmministrativa.Ruolo.ALTRO) {
            entity.setRuolo(direzione == Direzione.ACQUISTO
                ? AnagraficaAmministrativa.Ruolo.FORNITORE : AnagraficaAmministrativa.Ruolo.CLIENTE);
        } else if (direzione == Direzione.ACQUISTO && entity.getRuolo() == AnagraficaAmministrativa.Ruolo.CLIENTE) {
            entity.setRuolo(AnagraficaAmministrativa.Ruolo.ENTRAMBI);
        } else if (direzione == Direzione.VENDITA && entity.getRuolo() == AnagraficaAmministrativa.Ruolo.FORNITORE) {
            entity.setRuolo(AnagraficaAmministrativa.Ruolo.ENTRAMBI);
        }
    }

    private boolean vuoto(String valore) {
        return valore == null || valore.isBlank();
    }

    private String limita(String valore, int massimo) {
        return valore == null || valore.isBlank() ? null
            : valore.length() <= massimo ? valore.trim() : valore.trim().substring(0, massimo);
    }

    private enum Direzione {
        ACQUISTO, VENDITA, NON_DETERMINATA
    }

    public record EsitoRiconoscimento(
        AnagraficaAmministrativa anagrafica,
        String stato,
        String motivazione
    ) {}
}
