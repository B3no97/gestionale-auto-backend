package com.example.gestionale_auto.amministrazione.service;

import com.example.gestionale_auto.amministrazione.dto.AnagraficaRequest;
import com.example.gestionale_auto.amministrazione.dto.DocumentoRequest;
import com.example.gestionale_auto.amministrazione.model.AllegatoAmministrativo;
import com.example.gestionale_auto.amministrazione.model.AnagraficaAmministrativa;
import com.example.gestionale_auto.amministrazione.model.DocumentoAmministrativo;
import com.example.gestionale_auto.amministrazione.repository.AllegatoAmministrativoRepository;
import com.example.gestionale_auto.amministrazione.repository.AnagraficaAmministrativaRepository;
import com.example.gestionale_auto.amministrazione.repository.DocumentoAmministrativoRepository;
import com.example.gestionale_auto.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AmministrazioneService {
    private final AnagraficaAmministrativaRepository anagrafiche;
    private final DocumentoAmministrativoRepository documenti;
    private final AllegatoAmministrativoRepository allegati;
    private final StorageDocumentiService storage;
    private final RiconoscimentoAnagraficaService riconoscimentoAnagrafica;

    @Transactional(readOnly = true)
    public List<AnagraficaAmministrativa> anagrafiche() {
        return anagrafiche.findAllByOrderByDenominazioneAsc();
    }

    @Transactional
    public AnagraficaAmministrativa creaAnagrafica(AnagraficaRequest request) {
        return anagrafiche.save(mappa(request, new AnagraficaAmministrativa()));
    }

    @Transactional
    public AnagraficaAmministrativa aggiornaAnagrafica(Long id, AnagraficaRequest request) {
        AnagraficaAmministrativa entity = anagrafiche.findById(id)
            .orElseThrow(() -> new NotFoundException("Anagrafica non trovata: " + id));
        return anagrafiche.save(mappa(request, entity));
    }

    private AnagraficaAmministrativa mappa(AnagraficaRequest r, AnagraficaAmministrativa e) {
        e.setDenominazione(r.denominazione().trim());
        e.setRuolo(r.ruolo());
        e.setPartitaIva(r.partitaIva());
        e.setCodiceFiscale(r.codiceFiscale());
        e.setIndirizzo(r.indirizzo());
        e.setComune(r.comune());
        e.setCap(r.cap());
        e.setProvincia(r.provincia());
        e.setEmail(r.email());
        e.setTelefono(r.telefono());
        e.setPec(r.pec());
        e.setCodiceSdi(r.codiceSdi());
        e.setNote(r.note());
        return e;
    }

    @Transactional(readOnly = true)
    public List<DocumentoAmministrativo> documenti() {
        return documenti.findAllByOrderByDataDocumentoDescIdDesc();
    }

    @Transactional
    public DocumentoAmministrativo creaDocumento(DocumentoRequest r) {
        DocumentoAmministrativo e = new DocumentoAmministrativo();
        e.setTipo(r.tipo());
        e.setStato(r.stato() == null ? DocumentoAmministrativo.Stato.BOZZA : r.stato());
        e.setNumeroDocumento(r.numeroDocumento());
        e.setDataDocumento(r.dataDocumento());
        e.setDataScadenza(r.dataScadenza());
        e.setImponibile(r.imponibile());
        e.setImposta(r.imposta());
        e.setTotale(r.totale());
        e.setValuta(r.valuta() == null || r.valuta().isBlank() ? "EUR" : r.valuta().toUpperCase());
        e.setDescrizione(r.descrizione());
        if (r.anagraficaId() != null) {
            e.setAnagrafica(anagrafiche.findById(r.anagraficaId())
                .orElseThrow(() -> new NotFoundException("Anagrafica non trovata: " + r.anagraficaId())));
        }
        return documenti.save(e);
    }

    @Transactional(readOnly = true)
    public String datiEstratti(Long documentoId) {
        DocumentoAmministrativo documento = documenti.findById(documentoId)
            .orElseThrow(() -> new NotFoundException("Documento non trovato: " + documentoId));
        return documento.getDatiEstratti();
    }

    @Transactional
    public DocumentoAmministrativo creaDocumentoImportato(DocumentoRequest request, String datiEstratti) {
        DocumentoAmministrativo documento = creaDocumento(request);
        RiconoscimentoAnagraficaService.EsitoRiconoscimento esito =
            riconoscimentoAnagrafica.riconosci(request, datiEstratti);
        if (documento.getAnagrafica() == null && esito.anagrafica() != null) {
            documento.setAnagrafica(esito.anagrafica());
        }
        documento.setDatiEstratti(riconoscimentoAnagrafica.aggiungiEsitoAlSnapshot(datiEstratti, esito));
        return documenti.save(documento);
    }

    @Transactional
    public DocumentoAmministrativo creaDocumentoImportato(DocumentoRequest request, String datiEstratti, MultipartFile file) throws IOException {
        DocumentoAmministrativo documento = creaDocumento(request);
        RiconoscimentoAnagraficaService.EsitoRiconoscimento esito =
            riconoscimentoAnagrafica.riconosci(request, datiEstratti);
        if (documento.getAnagrafica() == null && esito.anagrafica() != null) {
            documento.setAnagrafica(esito.anagrafica());
        }
        documento.setDatiEstratti(riconoscimentoAnagrafica.aggiungiEsitoAlSnapshot(datiEstratti, esito));
        documento = documenti.save(documento);
        aggiungiAllegato(documento.getId(), file);
        return documento;
    }

    @Transactional
    public AllegatoAmministrativo aggiungiAllegato(Long documentoId, MultipartFile file) throws IOException {
        DocumentoAmministrativo documento = documenti.findById(documentoId)
            .orElseThrow(() -> new NotFoundException("Documento non trovato: " + documentoId));
        byte[] contenuto = file.getBytes();
        String hash = sha256(contenuto);
        String path = storage.salva(file);
        try {
            AllegatoAmministrativo a = new AllegatoAmministrativo();
            a.setDocumento(documento);
            a.setNomeOriginale(nomeOriginaleSicuro(file.getOriginalFilename()));
            a.setPercorsoStorage(path);
            a.setTipoContenuto(file.getContentType());
            a.setDimensioneBytes(file.getSize());
            a.setSha256(hash);
            AllegatoAmministrativo salvato = allegati.save(a);
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status != STATUS_COMMITTED) storage.elimina(path);
                    }
                });
            }
            return salvato;
        } catch (RuntimeException ex) {
            storage.elimina(path);
            throw ex;
        }
    }

    @Transactional(readOnly = true)
    public AllegatoAmministrativo allegato(Long id) {
        return allegati.findById(id).orElseThrow(() -> new NotFoundException("Allegato non trovato: " + id));
    }

    @Transactional(readOnly = true)
    public List<AllegatoAmministrativo> allegatiDocumento(Long documentoId) {
        if (!documenti.existsById(documentoId)) throw new NotFoundException("Documento non trovato: " + documentoId);
        return allegati.findAllByDocumentoIdOrderByCaricatoIlDesc(documentoId);
    }

    public byte[] scarica(AllegatoAmministrativo allegato) throws IOException {
        return storage.leggi(allegato.getPercorsoStorage());
    }

    public String presignedDownloadUrl(String percorsoStorage) {
        return storage.presignedDownloadUrl(percorsoStorage);
    }

    public long presignedDownloadTtlSeconds() {
        return storage.presignedDownloadTtlSeconds();
    }

    private String nomeOriginaleSicuro(String nome) {
        if (nome == null || nome.isBlank()) return "documento";
        String sicuro = nome.replaceAll("[\\\\/\\p{Cntrl}]", "_");
        return sicuro.length() > 255 ? sicuro.substring(sicuro.length() - 255) : sicuro;
    }

    private String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 non disponibile", e);
        }
    }
}
