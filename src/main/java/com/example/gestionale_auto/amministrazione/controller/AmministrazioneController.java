package com.example.gestionale_auto.amministrazione.controller;

import com.example.gestionale_auto.amministrazione.dto.AnagraficaRequest;
import com.example.gestionale_auto.amministrazione.dto.AutomazioneContabileView;
import com.example.gestionale_auto.amministrazione.dto.DocumentoRequest;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneConfermaRequest;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneBozzaFatturaRequest;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneBozzaFatturaResponse;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneConfermaBozzaRequest;
import com.example.gestionale_auto.amministrazione.dto.CompilazioneManualeBozzaRequest;
import com.example.gestionale_auto.amministrazione.dto.CompilazioneManualeConfermaRequest;
import com.example.gestionale_auto.amministrazione.dto.CompilazioneManualeResponse;
import com.example.gestionale_auto.amministrazione.dto.ConfermaFatturaUnificataRequest;
import com.example.gestionale_auto.amministrazione.dto.ConfermaFatturaUnificataResponse;
import com.example.gestionale_auto.amministrazione.service.CompilazioneManualeAttiService;
import com.example.gestionale_auto.iva.dto.RevisioneIvaDocumentoRequest;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneCodaView;
import com.example.gestionale_auto.amministrazione.service.CodaImportazioniService;
import com.example.gestionale_auto.amministrazione.dto.ImportazionePreview;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneZipElemento;
import com.example.gestionale_auto.amministrazione.dto.ImportazioneZipAnteprimaResponse;
import com.example.gestionale_auto.amministrazione.service.ImportazioneDocumentoService;
import com.example.gestionale_auto.amministrazione.service.ImportazioneAutomaticaService;
import com.example.gestionale_auto.amministrazione.service.ImportazioneZipService;
import com.example.gestionale_auto.amministrazione.model.AllegatoAmministrativo;
import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.service.AmministrazioneService;
import com.example.gestionale_auto.amministrazione.service.ArchiviazioneDocumentiService;
import com.example.gestionale_auto.amministrazione.dto.ArchiviazioneDocumentiPreviewRequest;
import com.example.gestionale_auto.amministrazione.dto.ArchiviazioneDocumentiPreviewResponse;
import com.example.gestionale_auto.amministrazione.dto.ArchiviazioneDocumentiExecuteRequest;
import com.example.gestionale_auto.amministrazione.dto.ArchiviazioneDocumentiEsito;
import com.example.gestionale_auto.amministrazione.dto.RipristinoDocumentoRequest;
import com.example.gestionale_auto.amministrazione.dto.ArchiviazioneCodaPreviewRequest;
import com.example.gestionale_auto.amministrazione.dto.ArchiviazioneCodaPreviewResponse;
import com.example.gestionale_auto.amministrazione.dto.ArchiviazioneCodaExecuteRequest;
import com.example.gestionale_auto.amministrazione.dto.ArchiviazioneCodaEsito;
import org.springframework.security.access.prepost.PreAuthorize;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/amministrazione")
@RequiredArgsConstructor
public class AmministrazioneController {
    private final AmministrazioneService service;
    private final ImportazioneDocumentoService importazione;
    private final ImportazioneAutomaticaService importazioneAutomatica;
    private final ImportazioneZipService importazioneZip;
    private final CodaImportazioniService codaImportazioni;
    private final CompilazioneManualeAttiService compilazioneManuale;
    private final com.example.gestionale_auto.iva.service.ConfermaIvaSingolaService confermaIvaSingola;
    private final com.example.gestionale_auto.iva.service.RevisioneIvaService revisioneIva;
    private final ArchiviazioneDocumentiService archiviazioneDocumenti;
    private final com.example.gestionale_auto.amministrazione.service.ImportazioneZipBatchService zipBatch;
    private final com.example.gestionale_auto.amministrazione.service.ImportazioneZipOrphanAuditService orphanAudit;
    private final com.example.gestionale_auto.amministrazione.service.SvuotaCodaImportazioniService svuotaCodaImportazioni;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.example.gestionale_auto.amministrazione.service.VeicoloImportazioneService veicoloImportazione;

    @GetMapping("/anagrafiche")
    public List<AnagraficaAmministrativa> anagrafiche() {
        return service.anagrafiche();
    }

    @PostMapping("/anagrafiche")
    public ResponseEntity<AnagraficaAmministrativa> creaAnagrafica(@Valid @RequestBody AnagraficaRequest request) {
        return ResponseEntity.status(201).body(service.creaAnagrafica(request));
    }

    @PutMapping("/anagrafiche/{id}")
    public AnagraficaAmministrativa aggiornaAnagrafica(@PathVariable Long id, @Valid @RequestBody AnagraficaRequest request) {
        return service.aggiornaAnagrafica(id, request);
    }

    @GetMapping("/documenti")
    public List<DocumentoAmministrativo> documenti() {
        return service.documenti();
    }

    @PostMapping("/documenti")
    public ResponseEntity<DocumentoAmministrativo> creaDocumento(@Valid @RequestBody DocumentoRequest request) {
        return ResponseEntity.status(201).body(service.creaDocumento(request));
    }

    @PostMapping("/documenti/archiviazione/anteprima")
    @PreAuthorize("hasRole('USER')")
    public ArchiviazioneDocumentiPreviewResponse anteprimaArchiviazioneDocumenti(
            @Valid @RequestBody ArchiviazioneDocumentiPreviewRequest request) {
        return archiviazioneDocumenti.anteprima(request);
    }

    @PostMapping("/documenti/archiviazione/esegui")
    @PreAuthorize("hasRole('USER')")
    public ArchiviazioneDocumentiEsito eseguiArchiviazioneDocumenti(
            @Valid @RequestBody ArchiviazioneDocumentiExecuteRequest request) {
        return archiviazioneDocumenti.esegui(request);
    }

    @PostMapping("/documenti/{id}/ripristina")
    @PreAuthorize("hasRole('USER')")
    public Map<String, Object> ripristinaDocumento(
            @PathVariable Long id, @Valid @RequestBody RipristinoDocumentoRequest request) {
        return archiviazioneDocumenti.ripristina(id, request);
    }

    @PostMapping("/importazioni/coda/archiviazione/anteprima")
    @PreAuthorize("hasRole('USER')")
    public ArchiviazioneCodaPreviewResponse anteprimaArchiviazioneCoda(
            @Valid @RequestBody ArchiviazioneCodaPreviewRequest request) {
        return archiviazioneDocumenti.anteprimaCoda(request);
    }

    @PostMapping("/importazioni/coda/archiviazione/esegui")
    @PreAuthorize("hasRole('USER')")
    public ArchiviazioneCodaEsito eseguiArchiviazioneCoda(
            @Valid @RequestBody ArchiviazioneCodaExecuteRequest request) {
        return archiviazioneDocumenti.archiviaCoda(request);
    }


    /** Svuotamento distruttivo della sola coda temporanea, riservato ad admin attivo. */
    @GetMapping("/importazioni/coda/svuota/anteprima")
    @PreAuthorize("@resetAdminAuthorizationService.isAdmin(authentication)")
    public com.example.gestionale_auto.amministrazione.service.SvuotaCodaImportazioniService.Anteprima anteprimaSvuotaCoda() {
        return svuotaCodaImportazioni.anteprima();
    }

    @PostMapping("/importazioni/coda/svuota")
    @PreAuthorize("@resetAdminAuthorizationService.isAdmin(authentication)")
    public com.example.gestionale_auto.amministrazione.service.SvuotaCodaImportazioniService.Esito svuotaCoda(@RequestBody Map<String, String> request) {
        return svuotaCodaImportazioni.esegui(request == null ? null : request.get("conferma"), request == null ? null : request.get("previewToken"));
    }

    @GetMapping("/importazioni/coda")
    public List<ImportazioneCodaView> codaImportazioni() {
        return codaImportazioni.coda();
    }


    @PostMapping(value = "/importazioni/acquisisci-manuale", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<CompilazioneManualeResponse> acquisisciAttoManuale(
            @RequestPart("file") MultipartFile file) throws IOException {
        CompilazioneManualeResponse result = compilazioneManuale.acquisisci(file);
        return ResponseEntity.status(result.duplicato() ? HttpStatus.OK : HttpStatus.CREATED).body(result);
    }

    @PostMapping(value = "/importazioni/atti-manuali", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<CompilazioneManualeResponse> creaAttoManualeSenzaFile() {
        return ResponseEntity.status(HttpStatus.CREATED).body(compilazioneManuale.creaBozzaSenzaPdf());
    }

    @PostMapping(value = "/importazioni/{id}/allegato-manuale", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<CompilazioneManualeResponse> allegaPdfAdAttoManuale(
            @PathVariable Long id, @RequestPart("file") MultipartFile file) throws IOException {
        return ResponseEntity.ok(compilazioneManuale.allegaPdf(id, file));
    }

    @GetMapping("/importazioni/{id}/bozza-manuale")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<CompilazioneManualeResponse> leggiBozzaAttoManuale(@PathVariable Long id) {
        return ResponseEntity.ok(compilazioneManuale.leggiBozza(id));
    }

    @PatchMapping(value = "/importazioni/{id}/bozza-manuale", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<CompilazioneManualeResponse> salvaBozzaAttoManuale(
            @PathVariable Long id, @RequestBody CompilazioneManualeBozzaRequest request) {
        return ResponseEntity.ok(compilazioneManuale.salvaBozza(id, request));
    }

    @PostMapping(value = "/importazioni/{id}/conferma-manuale", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<CompilazioneManualeResponse> confermaAttoManuale(
            @PathVariable Long id, @Valid @RequestBody CompilazioneManualeConfermaRequest request) {
        return ResponseEntity.ok(compilazioneManuale.conferma(id, request));
    }

    @GetMapping("/importazioni/{id}/originale")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<ByteArrayResource> originaleAttoManuale(@PathVariable Long id) throws IOException {
        CompilazioneManualeAttiService.OriginalePdf originale = compilazioneManuale.originale(id);
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(originale.tipoContenuto()))
            .contentLength(originale.contenuto().length)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                .filename(originale.nomeOriginale(), StandardCharsets.UTF_8).build().toString())
            .header(HttpHeaders.CACHE_CONTROL, "private, no-store, max-age=0")
            .header("X-Content-Type-Options", "nosniff")
            .header("Content-Security-Policy", "sandbox")
            .body(new ByteArrayResource(originale.contenuto()));
    }

    @GetMapping("/importazioni/{id}/bozza-fattura")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<ImportazioneBozzaFatturaResponse> leggiBozzaFattura(@PathVariable Long id) {
        return ResponseEntity.ok(codaImportazioni.leggiBozzaFattura(id));
    }

    @PatchMapping(value = "/importazioni/{id}/bozza-fattura", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<ImportazioneBozzaFatturaResponse> salvaBozzaFattura(@PathVariable Long id,
            @Valid @RequestBody ImportazioneBozzaFatturaRequest request) {
        return ResponseEntity.ok(codaImportazioni.salvaBozzaFattura(id, request));
    }


    @PostMapping(value = "/importazioni/{id}/conferma-fattura", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<Map<String, Object>> confermaBozzaFattura(@PathVariable Long id,
            @Valid @RequestBody ImportazioneConfermaBozzaRequest request) throws IOException {
        DocumentoAmministrativo documento = codaImportazioni.confermaBozzaFattura(id, request.versioneAttesa());
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("id", documento.getId());
        body.put("tipo", documento.getTipo() == null ? null : documento.getTipo().name());
        body.put("stato", documento.getStato() == null ? null : documento.getStato().name());
        body.put("numeroDocumento", documento.getNumeroDocumento());
        body.put("dataDocumento", documento.getDataDocumento());
        body.put("dataScadenza", documento.getDataScadenza());
        body.put("imponibile", documento.getImponibile());
        body.put("imposta", documento.getImposta());
        body.put("totale", documento.getTotale());
        body.put("valuta", documento.getValuta());
        body.put("descrizione", documento.getDescrizione());
        return ResponseEntity.ok(body);
    }

    private Long parseVeicoloId(String value) {
        try { return value == null ? null : Long.valueOf(value); }
        catch (NumberFormatException ignored) { return null; }
    }

    @PostMapping(value = "/importazioni/{id}/conferma-unificata", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('USER')")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<ConfermaFatturaUnificataResponse> confermaFatturaUnificata(@PathVariable Long id,
            @Valid @RequestBody ConfermaFatturaUnificataRequest request) throws IOException {
        if (request.prevalidazioneN5() != null) {
            if (veicoloImportazione == null) {
                throw new org.springframework.web.server.ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "REGIME_NON_VALIDATO: verifica del veicolo non disponibile; nessuna classificazione N5 è stata applicata.");
            }
            var verificaVeicolo = veicoloImportazione.validaSelezione(id,
                parseVeicoloId(request.prevalidazioneN5().veicoloId()), 1);
            if (verificaVeicolo.codiceErrore() != null) {
                throw new org.springframework.web.server.ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    verificaVeicolo.codiceErrore() + ": " + verificaVeicolo.messaggio()
                        + (verificaVeicolo.riga() == null ? "" : " (riga " + verificaVeicolo.riga() + ")"));
            }
        }
        if (request.decisioneIva() == null) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "La decisione IVA è obbligatoria per la conferma della fattura.");
        }
        DocumentoAmministrativo documento = codaImportazioni.confermaBozzaFatturaUnificata(id, request.versioneAttesa());
        // Il marker e l'hash vengono calcolati sui riepiloghi effettivi della bozza
        // appena acquisita, non su uno snapshot precedente rimasto in memoria UI.
        revisioneIva.aggiornaRiferimentoAnalisi(documento.getId());
        try {
            if (request.prevalidazioneN5() != null) {
                revisioneIva.prevalidaN5(documento.getId(), request.prevalidazioneN5());
            }
            Map<String, Object> iva = confermaIvaSingola.conferma(documento.getId(), request.decisioneIva());
            return ResponseEntity.ok(ConfermaFatturaUnificataResponse.da(documento, iva));
        } catch (org.springframework.web.server.ResponseStatusException e) {
            throw new org.springframework.web.server.ResponseStatusException(e.getStatusCode(),
                "Conferma unificata non completata nella fase IVA: " + e.getReason()
                    + " Le modifiche documentali della richiesta sono state annullate; ripetere la conferma dopo la correzione.");
        } catch (RuntimeException e) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Conferma unificata non completata nella fase IVA per un errore di validazione o registrazione. "
                    + "Le modifiche documentali della richiesta sono state annullate; verificare la revisione e riprovare.");
        }
    }

    @PostMapping(value = "/importazioni/acquisisci", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImportazioneCodaView> acquisisciImportazione(
            @RequestPart("file") MultipartFile file) throws IOException {
        return ResponseEntity.status(201).body(codaImportazioni.acquisisci(file));
    }

    @PostMapping(value = "/importazioni/zip-batch", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<com.example.gestionale_auto.amministrazione.service.ImportazioneZipBatchService.Risultato> acquisisciZipBatch(
            @RequestPart("file") MultipartFile archivio) throws IOException {
        return ResponseEntity.status(202).body(zipBatch.processa(archivio));
    }

    @GetMapping("/importazioni/zip-batch/{id}")
    @PreAuthorize("hasRole('USER')")
    public com.example.gestionale_auto.amministrazione.service.ImportazioneZipBatchService.StatoBatch statoZipBatch(@PathVariable Long id) {
        return zipBatch.stato(id);
    }

    @GetMapping("/importazioni/zip-batch/{id}/voci")
    @PreAuthorize("hasRole('USER')")
    public List<com.example.gestionale_auto.amministrazione.dto.ImportazioneZipBatchVoceResponse> vociZipBatch(@PathVariable Long id) {
        return zipBatch.voci(id);
    }

    @PostMapping("/importazioni/zip-orphan-scan")
    @PreAuthorize("hasRole('USER')")
    public com.example.gestionale_auto.amministrazione.dto.OrphanScanResponse dryRunOrphanScan() {
        return orphanAudit.dryRunStorage();
    }

    @GetMapping("/importazioni/zip-orphan-scan")
    @PreAuthorize("hasRole('USER')")
    public List<com.example.gestionale_auto.amministrazione.dto.OrphanScanResponse> elencoOrphanScan() {
        return orphanAudit.elenco();
    }

    @PostMapping(value = "/importazioni/anteprima-zip-riepilogo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportazioneZipAnteprimaResponse anteprimaZipRiepilogo(@RequestPart("file") MultipartFile archivio) throws IOException {
        return codaImportazioni.anteprimaZip(archivio);
    }

    @PostMapping(value = "/importazioni/acquisisci-zip", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<List<ImportazioneCodaView>> acquisisciImportazioneZip(
            @RequestPart("file") MultipartFile archivio) throws IOException {
        return ResponseEntity.status(201).body(codaImportazioni.acquisisciZip(archivio));
    }

    @PostMapping("/importazioni/{id}/ignora")
    public ResponseEntity<Map<String, Object>> ignoraImportazionePersistente(@PathVariable Long id) {
        codaImportazioni.ignora(id);
        return ResponseEntity.ok(Map.of("id", id, "stato", "IGNORATA"));
    }

    @PostMapping("/importazioni/{id}/conferma")
    public ResponseEntity<DocumentoAmministrativo> confermaImportazionePersistente(
            @PathVariable Long id, @Valid @RequestBody ImportazioneConfermaRequest request) throws IOException {
        return ResponseEntity.status(201).body(codaImportazioni.conferma(id, request));
    }

    @GetMapping("/documenti/{id}/automazione-contabile")
    public ResponseEntity<AutomazioneContabileView> statoAutomazioneContabile(@PathVariable Long id) {
        return ResponseEntity.ok(importazioneAutomatica.statoAutomazione(id));
    }

    @PostMapping("/documenti/{id}/riprova-autocontabilizzazione")
    public ResponseEntity<DocumentoAmministrativo> riprovaAutocontabilizzazione(@PathVariable Long id) {
        return ResponseEntity.ok(importazioneAutomatica.riprova(id));
    }

    @PostMapping(value = "/importazioni/{id}/verifica-pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<ByteArrayResource> pdfVerificaImportazionePersistente(@PathVariable Long id) throws IOException {
        byte[] pdf = codaImportazioni.pdfVerifica(id);
        return ResponseEntity.ok()
            .contentType(MediaType.APPLICATION_PDF)
            .contentLength(pdf.length)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename("documento-verifica.pdf", StandardCharsets.UTF_8).build().toString())
            .body(new ByteArrayResource(pdf));
    }

    @PostMapping(value = "/importazioni/anteprima", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportazionePreview anteprimaImportazione(@RequestPart("file") MultipartFile file) throws IOException {
        return importazione.analizza(file);
    }

    @PostMapping(value = "/importazioni/anteprima-zip", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public List<ImportazioneZipElemento> anteprimaImportazioneZip(@RequestPart("file") MultipartFile file) throws IOException {
        return importazioneZip.analizza(file);
    }

    @PostMapping(value = "/importazioni/verifica-pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<ByteArrayResource> pdfVerificaXml(@RequestPart("file") MultipartFile file) throws IOException {
        byte[] pdf = importazione.generaPdfVerificaXml(file);
        String nome = file.getOriginalFilename() == null ? "fattura.xml" : file.getOriginalFilename();
        String nomePdf = nome.replaceAll("(?i)\\.xml$", "") + "-verifica.pdf";
        return ResponseEntity.ok()
            .contentType(MediaType.APPLICATION_PDF)
            .contentLength(pdf.length)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename(nomePdf, StandardCharsets.UTF_8).build().toString())
            .body(new ByteArrayResource(pdf));
    }

    @PostMapping(value = "/importazioni/conferma", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<DocumentoAmministrativo> confermaImportazione(
            @Valid @RequestBody ImportazioneConfermaRequest request) {
        return ResponseEntity.status(201).body(importazioneAutomatica.conferma(request));
    }

    @PostMapping(value = "/importazioni/conferma", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentoAmministrativo> confermaImportazionePdf(
            @RequestPart("file") MultipartFile file,
            @Valid @RequestPart("dati") ImportazioneConfermaRequest request) throws IOException {
        return ResponseEntity.status(201).body(importazioneAutomatica.conferma(file, request));
    }


    @PostMapping(value = "/importazioni/conferma-zip", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentoAmministrativo> confermaImportazioneZip(
            @RequestPart("file") MultipartFile archivio,
            @RequestPart("percorsoEntry") String percorsoEntry,
            @Valid @RequestPart("dati") ImportazioneConfermaRequest request) throws IOException {
        MultipartFile xmlOriginale = importazioneZip.estrai(archivio, percorsoEntry);
        return ResponseEntity.status(201).body(importazioneAutomatica.conferma(xmlOriginale, request));
    }

    @GetMapping(value = "/documenti/{id}/dati-estratti", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> datiEstratti(@PathVariable Long id) {
        String dati = service.datiEstratti(id);
        return dati == null || dati.isBlank()
            ? ResponseEntity.status(org.springframework.http.HttpStatus.NO_CONTENT).<String>build()
            : ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(dati);
    }

    @GetMapping("/documenti/{id}/allegati")
    public List<AllegatoView> allegati(@PathVariable Long id) {
        return service.allegatiDocumento(id).stream().map(AllegatoView::from).toList();
    }

    @PostMapping(value = "/documenti/{id}/allegati", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<AllegatoView> aggiungiAllegato(@PathVariable Long id, @RequestPart("file") MultipartFile file) throws IOException {
        return ResponseEntity.status(201).body(AllegatoView.from(service.aggiungiAllegato(id, file)));
    }

    @GetMapping("/allegati/{id}/download-url")
    public ResponseEntity<?> urlDownload(@PathVariable Long id) {
        AllegatoAmministrativo allegato = service.allegato(id);
        String url = service.presignedDownloadUrl(allegato.getPercorsoStorage());
        if (url == null) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("error", "Allegato legacy: utilizzare il download autenticato"));
        }
        return ResponseEntity.ok(new DownloadUrlView(url, service.presignedDownloadTtlSeconds()));
    }

    @GetMapping("/allegati/{id}/download")
    public ResponseEntity<ByteArrayResource> scarica(@PathVariable Long id) throws IOException {
        AllegatoAmministrativo a = service.allegato(id);
        byte[] bytes = service.scarica(a);
        String tipo = "application/octet-stream".equals(a.getTipoContenuto()) ? "application/xml" : a.getTipoContenuto();
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(tipo))
            .contentLength(bytes.length)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename(a.getNomeOriginale(), StandardCharsets.UTF_8).build().toString())
            .body(new ByteArrayResource(bytes));
    }

    public record DownloadUrlView(String url, long expiresInSeconds) {}

    public record AllegatoView(Long id, String nomeOriginale, String tipoContenuto, long dimensioneBytes, String sha256, java.time.Instant caricatoIl) {
        static AllegatoView from(AllegatoAmministrativo a) {
            return new AllegatoView(a.getId(), a.getNomeOriginale(), a.getTipoContenuto(), a.getDimensioneBytes(), a.getSha256(), a.getCaricatoIl());
        }
    }
}
